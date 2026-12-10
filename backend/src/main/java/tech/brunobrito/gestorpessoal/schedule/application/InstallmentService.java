package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.Installment;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentPlan;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentSplit;
import tech.brunobrito.gestorpessoal.schedule.domain.PlanSource;
import tech.brunobrito.gestorpessoal.schedule.domain.PlanStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.InstallmentPlanRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.InstallmentRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/**
 * Parcelamentos de boleto e carnê do tenant ativo (docs/architecture.md §10.5, RN-30 a RN-37) e o plano das compras
 * parceladas no cartão (RN-95), que fica fora das telas de parcelamento: as parcelas dele entram nas faturas.
 */
@Service
public class InstallmentService {

    /** Uma parcela da compra no cartão: o id, o número e o valor (RN-32). */
    public record CardInstallment(UUID id, int number, BigDecimal amount) {
    }

    /** A posição de uma parcela no plano: "parcela {number} de {count}". */
    /** Uma parcela do cronograma do empréstimo (RN-103): valor, amortização e juros (nulos na parcela informada). */
    public record LoanParcel(int number, BigDecimal amount, BigDecimal principal, BigDecimal interest) {
    }

    /** Uma parcela do empréstimo e o lançamento dela, com a situação efetiva (com atrasado). */
    public record LoanInstallment(int number, BigDecimal amount, BigDecimal principal, BigDecimal interest,
                                  LocalDate dueDate, UUID entryId, BigDecimal entryAmount, String status) {
    }

    public record InstallmentPosition(int number, int count) {
    }

    static final String ENTITY_TYPE = "INSTALLMENT_PLAN";
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
    /** O maior total que cabe em NUMERIC(15,2). */
    private static final BigDecimal MAX_TOTAL = new BigDecimal("9999999999999.99");
    private static final int REASON_MAX = 255;

    private final InstallmentPlanRepository plans;
    private final InstallmentRepository installments;
    private final ScheduledEntryRepository entries;
    private final EntryReferences references;
    private final EntryBatch batch;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final Clock clock;

    public InstallmentService(InstallmentPlanRepository plans, InstallmentRepository installments,
                              ScheduledEntryRepository entries, EntryReferences references, EntryBatch batch,
                              TenantService tenantService, AuditLog auditLog, Clock clock) {
        this.plans = plans;
        this.installments = installments;
        this.entries = entries;
        this.references = references;
        this.batch = batch;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /** Os parcelamentos, do mais recente ao mais antigo, sem as parcelas. */
    @Transactional(readOnly = true)
    public List<InstallmentPlanResponse> list() {
        List<InstallmentPlan> found = plans.findBySourceType(PlanSource.MANUAL, NEWEST_FIRST);
        Map<UUID, List<Parcel>> parcels = parcelsOf(found.stream().map(InstallmentPlan::getId).toList());
        LocalDate today = today();
        return found.stream()
                .map(plan -> response(plan, parcels.getOrDefault(plan.getId(), List.of()), today, false))
                .toList();
    }

    /** Um parcelamento, com cada parcela e o lançamento dela. */
    @Transactional(readOnly = true)
    public InstallmentPlanResponse get(UUID id) {
        InstallmentPlan plan = plans.findById(id).filter(InstallmentService::isManual)
                .orElseThrow(ScheduleException::planNotFound);
        return response(plan, parcelsOf(List.of(id)).getOrDefault(id, List.of()), today(), true);
    }

    /**
     * Cria o plano, as N parcelas e um lançamento a pagar por parcela, "{descrição} ({k}/{N})", numa transação
     * só (RN-30 a RN-34). Os centavos do arredondamento vão para a 1ª parcela. Audita a criação com as parcelas.
     */
    @Transactional
    public InstallmentPlanResponse create(UUID userId, InstallmentPlanCommand command) {
        Map<String, String> errors = new LinkedHashMap<>();
        InstallmentSplit split = split(command, errors);
        references.checkCategory(command.categoryId(), EntryDirection.OUT, null, errors);
        references.checkAccount(command.accountId(), null, errors);
        if (!errors.isEmpty()) {
            throw ScheduleException.invalid(errors);
        }
        UUID tenantId = TenantContextHolder.require();
        InstallmentPlan plan = plans.save(InstallmentPlan.create(tenantId, userId, command.description(),
                split.total(), command.installmentCount(), command.firstDueDate(), command.categoryId(),
                command.accountId()));
        List<Parcel> parcels = new ArrayList<>();
        int count = command.installmentCount();
        for (InstallmentSplit.Part part : split.parts()) {
            Installment installment = installments.save(Installment.create(tenantId, plan.getId(), part.number(),
                    part.amount(), part.dueDate()));
            ScheduledEntry entry = entries.save(ScheduledEntry.fromInstallment(tenantId, userId,
                    command.description() + " (" + part.number() + "/" + count + ")", part.amount(),
                    part.dueDate(), command.categoryId(), command.accountId(), installment.getId()));
            parcels.add(new Parcel(installment, entry));
        }
        auditLog.record(ENTITY_TYPE, plan.getId(), "CREATE", null, snapshot(plan, split));
        return response(plan, parcels, today(), false);
    }

    /**
     * Cancela o parcelamento com motivo (RN-35): os lançamentos ainda sem quitação são cancelados com
     * "Parcelamento cancelado: {motivo}"; os quitados ou parcialmente quitados ficam. Cada lançamento cancelado
     * e o plano são auditados.
     */
    @Transactional
    public InstallmentPlanResponse cancel(UUID id, String reason) {
        InstallmentPlan plan = plans.findByIdForUpdate(id).filter(InstallmentService::isManual)
                .orElseThrow(ScheduleException::planNotFound);
        if (plan.getStatus() == PlanStatus.CANCELED) {
            throw ScheduleException.planCanceled();
        }
        plan.cancel(clock.instant(), reason);
        List<UUID> installmentIds = installments.findByPlanIdInOrderByNumber(List.of(id)).stream()
                .map(Installment::getId).toList();
        String entryReason = "Parcelamento cancelado: " + reason;
        batch.cancel(entries.findPendingOfInstallmentsForUpdate(installmentIds),
                entryReason.length() <= REASON_MAX ? entryReason : entryReason.substring(0, REASON_MAX));
        auditLog.record(ENTITY_TYPE, id, "CANCEL", Map.of("status", PlanStatus.ACTIVE.name()),
                Map.of("status", PlanStatus.CANCELED.name(), "cancelReason", reason));
        return get(id);
    }

    /** O plano da compra no cartão só aparece pela compra e pelas faturas (RN-95). */
    private static boolean isManual(InstallmentPlan plan) {
        return plan.getSourceType() == PlanSource.MANUAL;
    }

    /**
     * Cria o plano da compra parcelada no cartão e as parcelas, na transação de quem grava a compra (RN-95): os
     * centavos vão para a 1ª (RN-32) e o vencimento de cada parcela é o da fatura em que ela cai
     * ({@code dueDates}, uma data por parcela). Sem lançamentos previstos nem auditoria (a compra é auditada).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<CardInstallment> createCardPlan(UUID userId, UUID transactionId, String description,
                                                BigDecimal total, List<LocalDate> dueDates) {
        UUID tenantId = TenantContextHolder.require();
        InstallmentSplit split = InstallmentSplit.fromTotal(total, dueDates.size(), dueDates.getFirst());
        InstallmentPlan plan = plans.save(InstallmentPlan.forCardPurchase(tenantId, userId, transactionId, description,
                split.total(), dueDates.size(), dueDates.getFirst()));
        List<CardInstallment> created = new ArrayList<>();
        for (InstallmentSplit.Part part : split.parts()) {
            Installment installment = installments.save(Installment.create(tenantId, plan.getId(), part.number(),
                    part.amount(), dueDates.get(part.number() - 1)));
            created.add(new CardInstallment(installment.getId(), part.number(), part.amount()));
        }
        // grava agora: os itens das faturas apontam para as parcelas
        installments.flush();
        return created;
    }

    /**
     * Cria o plano do empréstimo, as parcelas (com amortização e juros) e um lançamento a pagar por parcela,
     * "{nome} ({k}/{N})", na categoria do contrato, com vencimentos mensais a partir do primeiro (RN-100), na
     * transação de quem grava o contrato. Devolve o id do plano.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createLoanPlan(UUID userId, UUID contractId, String name, UUID categoryId, LocalDate firstDueDate,
                               List<LoanParcel> parcels) {
        UUID tenantId = TenantContextHolder.require();
        BigDecimal total = parcels.stream().map(LoanParcel::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        InstallmentPlan plan = plans.save(InstallmentPlan.forLoan(tenantId, userId, contractId, name, total,
                parcels.size(), firstDueDate, categoryId));
        int count = parcels.size();
        for (LoanParcel parcel : parcels) {
            LocalDate dueDate = firstDueDate.plusMonths(parcel.number() - 1L);
            Installment installment = installments.save(Installment.forLoan(tenantId, plan.getId(), parcel.number(),
                    parcel.amount(), dueDate, parcel.principal(), parcel.interest()));
            entries.save(ScheduledEntry.fromInstallment(tenantId, userId, name + " (" + parcel.number() + "/" + count
                    + ")", parcel.amount(), dueDate, categoryId, null, installment.getId()));
        }
        return plan.getId();
    }

    /**
     * Cancela o plano do empréstimo e os lançamentos ainda sem quitação, com "Contrato cancelado: {motivo}" (RN-106),
     * na transação de quem cancela o contrato.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelLoanPlan(UUID contractId, String reason) {
        InstallmentPlan plan = plans.findByLoanContractIdForUpdate(contractId)
                .orElseThrow(() -> new IllegalStateException("Contrato sem plano: " + contractId));
        plan.cancel(clock.instant(), reason.length() <= REASON_MAX ? reason : reason.substring(0, REASON_MAX));
        List<UUID> installmentIds = installments.findByPlanIdInOrderByNumber(List.of(plan.getId())).stream()
                .map(Installment::getId).toList();
        String entryReason = "Contrato cancelado: " + reason;
        batch.cancel(entries.findPendingOfInstallmentsForUpdate(installmentIds),
                entryReason.length() <= REASON_MAX ? entryReason : entryReason.substring(0, REASON_MAX));
    }

    /** As parcelas de cada contrato pedido, em ordem, com o lançamento e a situação de cada uma (RN-104, RN-105). */
    @Transactional(readOnly = true)
    public Map<UUID, List<LoanInstallment>> loanInstallments(Collection<UUID> contractIds) {
        if (contractIds.isEmpty()) {
            return Map.of();
        }
        List<InstallmentPlan> found = plans.findByLoanContractIdIn(contractIds);
        Map<UUID, List<Parcel>> parcels = parcelsOf(found.stream().map(InstallmentPlan::getId).toList());
        LocalDate today = today();
        Map<UUID, List<LoanInstallment>> result = new HashMap<>();
        for (InstallmentPlan plan : found) {
            result.put(plan.getLoanContractId(), parcels.getOrDefault(plan.getId(), List.of()).stream()
                    .map(parcel -> new LoanInstallment(parcel.installment().getNumber(), parcel.installment().getAmount(),
                            parcel.installment().getPrincipalAmount(), parcel.installment().getInterestAmount(),
                            parcel.entry().getDueDate(), parcel.entry().getId(), parcel.entry().getAmount(),
                            EntryResponse.effectiveStatus(parcel.entry(), today)))
                    .toList());
        }
        return result;
    }

    /** Cancela o plano da compra no cartão, se ela foi parcelada (RN-98), com o motivo cortado em 255. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelCardPlan(UUID transactionId, String reason) {
        plans.findByTransactionIdForUpdate(transactionId).ifPresent(plan -> plan.cancel(clock.instant(),
                reason.length() <= REASON_MAX ? reason : reason.substring(0, REASON_MAX)));
    }

    /** O número de cada parcela pedida e quantas o plano dela tem. */
    @Transactional(readOnly = true)
    public Map<UUID, InstallmentPosition> positionsOf(Collection<UUID> installmentIds) {
        if (installmentIds.isEmpty()) {
            return Map.of();
        }
        List<Installment> found = installments.findAllById(installmentIds);
        Map<UUID, Integer> counts = plans.findAllById(found.stream().map(Installment::getPlanId).distinct().toList())
                .stream().collect(Collectors.toMap(InstallmentPlan::getId, InstallmentPlan::getInstallmentCount));
        return found.stream().collect(Collectors.toMap(Installment::getId,
                installment -> new InstallmentPosition(installment.getNumber(), counts.get(installment.getPlanId()))));
    }

    /** Divide pelo valor informado; os erros de valor vão para o campo (RN-31, RN-32). */
    private static InstallmentSplit split(InstallmentPlanCommand command, Map<String, String> errors) {
        boolean hasTotal = command.totalAmount() != null;
        boolean hasInstallment = command.installmentAmount() != null;
        if (hasTotal == hasInstallment) {
            errors.put("totalAmount", hasTotal
                    ? "Informe só um: o valor total ou o valor da parcela."
                    : "Informe o valor total ou o valor da parcela.");
            return null;
        }
        if (hasInstallment) {
            InstallmentSplit split = InstallmentSplit.fromInstallment(command.installmentAmount(),
                    command.installmentCount(), command.firstDueDate());
            if (split.total().compareTo(MAX_TOTAL) > 0) {
                errors.put("installmentAmount", "O total passa do limite.");
                return null;
            }
            return split;
        }
        try {
            return InstallmentSplit.fromTotal(command.totalAmount(), command.installmentCount(),
                    command.firstDueDate());
        } catch (IllegalArgumentException ex) {
            errors.put("totalAmount", "Cada parcela ficaria abaixo de R$ 0,01.");
            return null;
        }
    }

    /** As parcelas de cada plano, pelo número, cada uma com o lançamento dela. */
    private Map<UUID, List<Parcel>> parcelsOf(Collection<UUID> planIds) {
        if (planIds.isEmpty()) {
            return Map.of();
        }
        List<Installment> found = installments.findByPlanIdInOrderByNumber(planIds);
        Map<UUID, ScheduledEntry> byInstallment = entries
                .findByInstallmentIdIn(found.stream().map(Installment::getId).toList()).stream()
                .collect(Collectors.toMap(ScheduledEntry::getInstallmentId, Function.identity()));
        return found.stream().collect(Collectors.groupingBy(Installment::getPlanId, LinkedHashMap::new,
                Collectors.mapping(installment -> new Parcel(installment, byInstallment.get(installment.getId())),
                        Collectors.toList())));
    }

    /**
     * Situação calculada (§12 item 70): cancelado; concluído quando nenhum lançamento está em aberto; senão
     * ativo. Quitadas = lançamentos quitados; próximo vencimento = o menor entre os em aberto.
     */
    private static InstallmentPlanResponse response(InstallmentPlan plan, List<Parcel> parcels, LocalDate today,
                                                    boolean withInstallments) {
        List<ScheduledEntry> open = parcels.stream().map(Parcel::entry).filter(ScheduledEntry::isOpen).toList();
        String status = plan.getStatus() == PlanStatus.CANCELED ? "CANCELED" : open.isEmpty() ? "FINISHED" : "ACTIVE";
        int paid = (int) parcels.stream().filter(parcel -> parcel.entry().getStatus() == EntryStatus.PAID).count();
        LocalDate next = open.stream().map(ScheduledEntry::getDueDate).min(Comparator.naturalOrder()).orElse(null);
        List<InstallmentPlanResponse.InstallmentView> views = !withInstallments ? null : parcels.stream()
                .sorted(Comparator.comparingInt(parcel -> parcel.installment().getNumber()))
                .map(parcel -> new InstallmentPlanResponse.InstallmentView(parcel.installment().getNumber(),
                        EntryResponse.money(parcel.installment().getAmount()), parcel.installment().getDueDate(),
                        new InstallmentPlanResponse.EntryRef(parcel.entry().getId(),
                                EntryResponse.money(parcel.entry().getAmount()), parcel.entry().getDueDate(),
                                EntryResponse.effectiveStatus(parcel.entry(), today))))
                .toList();
        return new InstallmentPlanResponse(plan.getId(), plan.getDescription(),
                EntryResponse.money(plan.getTotalAmount()), plan.getInstallmentCount(), plan.getFirstDueDate(),
                plan.getCategoryId(), plan.getAccountId(), status, paid, next, plan.getCancelReason(), views);
    }

    private LocalDate today() {
        return tenantService.today(TenantContextHolder.require());
    }

    /** Valores do plano para a auditoria (RN-70), com o cronograma original. */
    private static Map<String, Object> snapshot(InstallmentPlan plan, InstallmentSplit split) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("description", plan.getDescription());
        values.put("totalAmount", EntryResponse.money(plan.getTotalAmount()));
        values.put("installmentCount", plan.getInstallmentCount());
        values.put("firstDueDate", plan.getFirstDueDate().toString());
        values.put("categoryId", plan.getCategoryId());
        values.put("accountId", plan.getAccountId());
        values.put("installments", split.parts().stream()
                .map(part -> Map.of("number", part.number(), "amount", EntryResponse.money(part.amount()),
                        "dueDate", part.dueDate().toString()))
                .toList());
        return values;
    }

    /** Uma parcela do cronograma e o lançamento dela. */
    private record Parcel(Installment installment, ScheduledEntry entry) {
    }
}
