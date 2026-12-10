package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.EntrySourceType;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.EntrySpecifications;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.PaymentAllocationRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionQueries;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionSummary;

/** Interface pública do módulo de lançamentos previstos. Todas as operações valem para o tenant ativo (RLS). */
@Service
public class ScheduleService {

    static final String ENTITY_TYPE = "SCHEDULED_ENTRY";
    static final int MAX_PAGE_SIZE = 100;
    private static final Sort OLDEST_DUE_FIRST = Sort.by(Sort.Order.asc("dueDate"), Sort.Order.asc("id"));
    private static final Sort NEWEST_DUE_FIRST = Sort.by(Sort.Order.desc("dueDate"), Sort.Order.desc("id"));

    private final ScheduledEntryRepository repository;
    private final PaymentAllocationRepository allocations;
    private final TransactionQueries transactionQueries;
    private final EntryBalances balances;
    private final EntryViews views;
    private final EntryReferences references;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final Clock clock;

    public ScheduleService(ScheduledEntryRepository repository, PaymentAllocationRepository allocations,
                           TransactionQueries transactionQueries, EntryBalances balances, EntryViews views,
                           EntryReferences references, TenantService tenantService, AuditLog auditLog, Clock clock) {
        this.repository = repository;
        this.allocations = allocations;
        this.transactionQueries = transactionQueries;
        this.balances = balances;
        this.views = views;
        this.references = references;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Uma página dos lançamentos da direção na situação pedida: em aberto e atrasados pelo vencimento mais
     * antigo; quitados e cancelados pelo mais recente. Os totais somam o que falta de todos os lançamentos
     * em aberto da direção (com os mesmos filtros, menos a situação) e, deles, dos atrasados.
     */
    @Transactional(readOnly = true)
    public EntryPage listEntries(EntryFilter filter, int page, int size) {
        LocalDate today = today();
        int pageNumber = Math.max(page, 0);
        int pageSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        boolean open = filter.situation() == EntrySituation.OPEN || filter.situation() == EntrySituation.OVERDUE;
        Page<ScheduledEntry> result = repository.findAll(
                specification(filter, situationOf(filter.situation()), today),
                PageRequest.of(pageNumber, pageSize, open ? OLDEST_DUE_FIRST : NEWEST_DUE_FIRST));
        List<EntryResponse> items = views.of(result.getContent(), today);
        return new EntryPage(items, pageNumber, pageSize, result.getTotalElements(), result.getTotalPages(),
                totals(filter, today));
    }

    private EntryPage.Totals totals(EntryFilter filter, LocalDate today) {
        List<ScheduledEntry> open = repository.findAll(specification(filter, EntrySpecifications.Situation.OPEN, today));
        Map<UUID, BigDecimal> paid = balances.paidAmounts(open.stream().map(ScheduledEntry::getId).toList());
        BigDecimal openTotal = BigDecimal.ZERO;
        BigDecimal overdueTotal = BigDecimal.ZERO;
        for (ScheduledEntry entry : open) {
            BigDecimal remaining = entry.getAmount().subtract(paid.get(entry.getId()));
            openTotal = openTotal.add(remaining);
            if (entry.getDueDate().isBefore(today)) {
                overdueTotal = overdueTotal.add(remaining);
            }
        }
        return new EntryPage.Totals(EntryResponse.money(openTotal), EntryResponse.money(overdueTotal));
    }

    private static org.springframework.data.jpa.domain.Specification<ScheduledEntry> specification(
            EntryFilter filter, EntrySpecifications.Situation situation, LocalDate today) {
        return EntrySpecifications.matching(filter.direction(), situation, today, filter.from(), filter.to(),
                filter.categoryId(), filter.accountId());
    }

    private static EntrySpecifications.Situation situationOf(EntrySituation situation) {
        return situation == null ? EntrySpecifications.Situation.OPEN : EntrySpecifications.Situation.valueOf(situation.name());
    }

    /**
     * Sugestão de quitação (RN-19): lançamentos em aberto da direção cujo restante é exatamente o valor e
     * que vencem até 7 dias antes ou depois da data ({@code date} nulo é hoje), pelo vencimento.
     */
    @Transactional(readOnly = true)
    public List<EntryResponse> matches(EntryDirection direction, BigDecimal amount, LocalDate date) {
        LocalDate today = today();
        LocalDate around = date == null ? today : date;
        List<ScheduledEntry> candidates = repository.findAll(EntrySpecifications.matching(direction,
                EntrySpecifications.Situation.OPEN, today, around.minusDays(7), around.plusDays(7), null, null),
                OLDEST_DUE_FIRST);
        Map<UUID, BigDecimal> paid = balances.paidAmounts(candidates.stream().map(ScheduledEntry::getId).toList());
        BigDecimal wanted = scaled(amount);
        return views.of(candidates.stream()
                .filter(entry -> entry.getAmount().subtract(paid.get(entry.getId())).compareTo(wanted) == 0)
                .toList(), today);
    }

    /** Um lançamento, com as quitações dele (as canceladas também, com a situação), da mais antiga à mais nova. */
    @Transactional(readOnly = true)
    public EntryResponse getEntry(UUID id) {
        ScheduledEntry entry = repository.findById(id).orElseThrow(ScheduleException::notFound);
        List<PaymentAllocation> found = allocations.findByScheduledEntryIdIn(List.of(id));
        Map<UUID, TransactionSummary> summaries = transactionQueries.summaries(
                found.stream().map(PaymentAllocation::getTransactionId).toList());
        List<EntrySettlement> settlements = found.stream()
                .filter(allocation -> summaries.containsKey(allocation.getTransactionId()))
                .map(allocation -> {
                    TransactionSummary transaction = summaries.get(allocation.getTransactionId());
                    return new EntrySettlement(transaction.id(), transaction.date(), transaction.accountId(),
                            EntryResponse.money(allocation.getAmount()),
                            EntryResponse.money(allocation.getInterestAmount()),
                            EntryResponse.money(allocation.getDiscountAmount()),
                            transaction.canceled() ? "CANCELED" : "POSTED");
                })
                .sorted(java.util.Comparator.comparing(EntrySettlement::date))
                .toList();
        return response(entry, settlements);
    }

    /** Um lançamento em aberto com o restante, para o dashboard e o saldo previsto (RN-40, RN-42). */
    public record OpenEntry(UUID id, boolean receivable, boolean invoice, LocalDate dueDate, BigDecimal remaining) {
    }

    private static final List<EntryStatus> OPEN = List.of(EntryStatus.PENDING, EntryStatus.PARTIALLY_PAID);

    /** Todos os lançamentos em aberto (pendentes e parciais), a pagar e a receber, com o restante. */
    @Transactional(readOnly = true)
    public List<OpenEntry> openEntries() {
        List<ScheduledEntry> open = repository.findByStatusIn(OPEN);
        Map<UUID, BigDecimal> paid = balances.paidAmounts(open.stream().map(ScheduledEntry::getId).toList());
        return open.stream()
                .map(entry -> new OpenEntry(entry.getId(), entry.getDirection() == EntryDirection.IN,
                        entry.getSourceType() == EntrySourceType.INVOICE, entry.getDueDate(),
                        entry.getAmount().subtract(paid.get(entry.getId()))))
                .toList();
    }

    /** Um lançamento a pagar em aberto, sem as faturas de cartão, com o que falta pagar (avisos, RN-131). */
    public record PayableDue(UUID id, String description, LocalDate dueDate, BigDecimal remaining) {
    }

    /** Os lançamentos a pagar em aberto (pendentes e parciais, sem faturas) que vencem no período. */
    @Transactional(readOnly = true)
    public List<PayableDue> payablesDueBetween(LocalDate from, LocalDate to) {
        List<ScheduledEntry> open = repository.findByDueDateBetweenAndStatusNotOrderByDueDateAscIdAsc(from, to,
                        EntryStatus.CANCELED).stream()
                .filter(entry -> OPEN.contains(entry.getStatus()) && entry.getDirection() == EntryDirection.OUT
                        && entry.getSourceType() != EntrySourceType.INVOICE)
                .toList();
        Map<UUID, BigDecimal> paid = balances.paidAmounts(open.stream().map(ScheduledEntry::getId).toList());
        return open.stream()
                .map(entry -> new PayableDue(entry.getId(), entry.getDescription(), entry.getDueDate(),
                        entry.getAmount().subtract(paid.get(entry.getId()))))
                .toList();
    }

    /** Os próximos lançamentos em aberto, a pagar e a receber, por vencimento (os atrasados primeiro). */
    @Transactional(readOnly = true)
    public List<EntryResponse> upcoming(int limit) {
        return views.of(repository.findByStatusInOrderByDueDateAscIdAsc(OPEN, PageRequest.of(0, limit)), today());
    }

    /** Os lançamentos que vencem no período, menos os cancelados, por vencimento (a agenda, RN-41). */
    @Transactional(readOnly = true)
    public List<EntryResponse> calendar(LocalDate from, LocalDate to) {
        return views.of(repository.findByDueDateBetweenAndStatusNotOrderByDueDateAscIdAsc(from, to,
                EntryStatus.CANCELED), today());
    }

    /** Cadastra um lançamento previsto (RN-10, RN-18) e audita a criação (RN-70). Não muda saldo nenhum. */
    @Transactional
    public EntryResponse createEntry(UUID userId, EntryCommand command) {
        UUID tenantId = TenantContextHolder.require();
        validate(command, null);
        ScheduledEntry entry = ScheduledEntry.create(tenantId, userId, command.direction(), command.description(),
                scaled(command.amount()), command.dueDate(), command.issueDate(), command.categoryId(),
                command.accountId(), command.notes());
        repository.save(entry);
        auditLog.record(ENTITY_TYPE, entry.getId(), "CREATE", null, snapshot(entry));
        return response(entry, null);
    }

    /**
     * Substitui os dados do lançamento enquanto ele estiver em aberto (RN-14). A direção não muda, e o valor
     * não fica abaixo do já quitado; igual ao quitado, o lançamento passa a quitado.
     */
    @Transactional
    public EntryResponse updateEntry(UUID id, EntryCommand command) {
        ScheduledEntry entry = findForUpdate(id);
        requireOpen(entry);
        validate(command, entry);
        Map<String, Object> before = snapshot(entry);
        entry.update(command.description(), scaled(command.amount()), command.dueDate(), command.issueDate(),
                command.categoryId(), command.accountId(), command.notes());
        balances.recalculate(List.of(entry));
        auditLog.record(ENTITY_TYPE, id, "UPDATE", before, snapshot(entry));
        return response(entry, null);
    }

    /**
     * Cancela o lançamento com motivo (RN-13): o restante deixa de ser esperado e as quitações que já
     * existem continuam valendo. Quitado não cancela; cancela-se a quitação antes.
     */
    @Transactional
    public EntryResponse cancelEntry(UUID id, String reason) {
        ScheduledEntry entry = findForUpdate(id);
        requireOpen(entry);
        String before = entry.getStatus().name();
        entry.cancel(clock.instant(), reason);
        auditLog.record(ENTITY_TYPE, id, "CANCEL", Map.of("status", before),
                Map.of("status", EntryStatus.CANCELED.name(), "cancelReason", reason));
        return response(entry, null);
    }

    /** Para alterar: trava a linha, para que cliques duplos, abas paralelas e quitações decidam um de cada vez. */
    private ScheduledEntry findForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(ScheduleException::notFound);
    }

    private static void requireOpen(ScheduledEntry entry) {
        if (entry.getSourceType() == EntrySourceType.INVOICE) {
            throw ScheduleException.invoiceEntry();
        }
        if (entry.getStatus() == EntryStatus.CANCELED) {
            throw ScheduleException.canceled();
        }
        if (entry.getStatus() == EntryStatus.PAID) {
            throw ScheduleException.paid();
        }
    }

    /**
     * Confere a direção, a categoria, a conta prevista e, na edição, o valor contra o já quitado. Todos os
     * problemas vão juntos num 400. {@code current} é o lançamento editado (nulo ao cadastrar): a categoria e a
     * conta que ele já usa podem continuar mesmo arquivadas.
     */
    private void validate(EntryCommand command, ScheduledEntry current) {
        Map<String, String> errors = new LinkedHashMap<>();
        EntryDirection direction = current == null ? command.direction() : current.getDirection();
        if (current != null && command.direction() != current.getDirection()) {
            errors.put("direction", "A direção não muda.");
        }
        references.checkCategory(command.categoryId(), direction, current == null ? null : current.getCategoryId(),
                errors);
        references.checkAccount(command.accountId(), current == null ? null : current.getAccountId(), errors);
        if (current != null) {
            BigDecimal paid = balances.paidAmounts(List.of(current.getId())).get(current.getId());
            if (scaled(command.amount()).compareTo(paid) < 0) {
                errors.put("amount", "O valor não pode ficar abaixo do já quitado.");
            }
        }
        if (!errors.isEmpty()) {
            throw ScheduleException.invalid(errors);
        }
    }

    private EntryResponse response(ScheduledEntry entry, List<EntrySettlement> settlements) {
        return views.one(entry, today(), settlements);
    }

    private LocalDate today() {
        return tenantService.today(TenantContextHolder.require());
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Valores do lançamento para a auditoria (RN-70). */
    static Map<String, Object> snapshot(ScheduledEntry entry) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("direction", entry.getDirection().name());
        values.put("description", entry.getDescription());
        values.put("amount", EntryResponse.money(entry.getAmount()));
        values.put("dueDate", entry.getDueDate().toString());
        values.put("issueDate", entry.getIssueDate() == null ? null : entry.getIssueDate().toString());
        values.put("categoryId", entry.getCategoryId());
        values.put("accountId", entry.getAccountId());
        values.put("notes", entry.getNotes());
        values.put("status", entry.getStatus().name());
        return values;
    }
}
