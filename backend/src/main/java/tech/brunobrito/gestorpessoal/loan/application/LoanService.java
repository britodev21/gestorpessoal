package tech.brunobrito.gestorpessoal.loan.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.category.application.CategorySummary;
import tech.brunobrito.gestorpessoal.loan.domain.AmortizationSystem;
import tech.brunobrito.gestorpessoal.loan.domain.LoanContract;
import tech.brunobrito.gestorpessoal.loan.domain.LoanSchedule;
import tech.brunobrito.gestorpessoal.loan.infrastructure.LoanContractRepository;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentService;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentService.LoanInstallment;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentService.LoanParcel;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/**
 * Empréstimos e financiamentos (docs/architecture.md §10.13, RN-100 a RN-106): o contrato, o cronograma no plano LOAN,
 * o recebimento na conta e o saldo devedor.
 */
@Service
public class LoanService {

    static final String ENTITY_TYPE = "LOAN_CONTRACT";
    private static final int MAX_INSTALLMENTS = 480;
    private static final BigDecimal MAX_RATE = BigDecimal.ONE;
    private static final String PAID = "PAID";
    private static final String CANCELED = "CANCELED";

    private final LoanContractRepository contracts;
    private final InstallmentService installments;
    private final TransactionService transactions;
    private final CategoryService categories;
    private final AccountService accounts;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final Clock clock;

    private final PlanService plans;

    public LoanService(LoanContractRepository contracts, InstallmentService installments,
                       TransactionService transactions, CategoryService categories, AccountService accounts,
                       TenantService tenantService, AuditLog auditLog, Clock clock, PlanService plans) {
        this.plans = plans;
        this.contracts = contracts;
        this.installments = installments;
        this.transactions = transactions;
        this.categories = categories;
        this.accounts = accounts;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /** O cronograma do contrato sem gravar nada (decisão 128). Não é só leitura: a conta é conferida com trava. */
    @Transactional
    public LoanResponse.Preview preview(LoanCommand command) {
        Valid valid = validate(command);
        List<LoanSchedule.Row> rows = schedule(valid);
        BigDecimal total = total(rows);
        return new LoanResponse.Preview(LoanResponse.money(total), LoanResponse.money(total.subtract(valid.principal())),
                rows.stream().map(row -> new LoanResponse.Installment(row.number(),
                        valid.firstDueDate().plusMonths(row.number() - 1L), LoanResponse.money(row.amount()),
                        LoanResponse.money(row.principal()), LoanResponse.money(row.interest()), null, "PENDING"))
                        .toList());
    }

    /**
     * Grava o contrato, o plano com as parcelas e os lançamentos (RN-100, RN-103) e, se houver conta, o recebimento
     * (RN-101), numa transação só.
     */
    @Transactional
    public LoanResponse create(UUID userId, LoanCommand command) {
        plans.requirePro(ProFeature.LOANS);
        UUID tenantId = TenantContextHolder.require();
        Valid valid = validate(command);
        LoanContract contract = contracts.saveAndFlush(LoanContract.create(tenantId, userId, valid.name(),
                valid.lender(), valid.principal(), valid.system(), valid.rate(), valid.installmentAmount(),
                valid.count(), valid.startDate(), valid.firstDueDate(), valid.categoryId(), valid.accountId(),
                blankToNull(command.notes())));
        List<LoanParcel> parcels = schedule(valid).stream()
                .map(row -> new LoanParcel(row.number(), row.amount(), row.principal(), row.interest())).toList();
        installments.createLoanPlan(userId, contract.getId(), contract.getName(), contract.getCategoryId(),
                contract.getFirstDueDate(), parcels);
        if (contract.getAccountId() != null) {
            contract.disbursedBy(transactions.createLoanDisbursement(userId, contract.getAccountId(),
                    contract.getPrincipalAmount(), contract.getStartDate(),
                    "Empréstimo recebido: " + contract.getName()));
        }
        auditLog.record(ENTITY_TYPE, contract.getId(), "CREATE", null, snapshot(contract));
        return response(contract, true);
    }

    /** Os contratos, dos mais novos aos mais antigos, com o saldo devedor e a próxima parcela, sem o cronograma. */
    @Transactional(readOnly = true)
    public List<LoanResponse> list() {
        List<LoanContract> found = contracts.findAllByOrderByCreatedAtDescIdDesc();
        Map<UUID, List<LoanInstallment>> parcels = installments.loanInstallments(
                found.stream().map(LoanContract::getId).toList());
        return found.stream().map(contract -> response(contract, parcels.getOrDefault(contract.getId(), List.of()),
                false)).toList();
    }

    @Transactional(readOnly = true)
    public LoanResponse get(UUID id) {
        return response(contracts.findById(id).orElseThrow(LoanException::notFound), true);
    }

    /** Cancela o contrato, as parcelas em aberto e o recebimento (RN-106). */
    @Transactional
    public LoanResponse cancel(UUID id, UUID userId, String reason) {
        LoanContract contract = contracts.findByIdForUpdate(id).orElseThrow(LoanException::notFound);
        if (contract.getStatus() == LoanContract.Status.CANCELED) {
            throw LoanException.canceled();
        }
        contract.cancel(clock.instant(), reason);
        installments.cancelLoanPlan(id, reason);
        if (contract.getDisbursementTransactionId() != null) {
            transactions.cancelLoanDisbursement(contract.getDisbursementTransactionId(), userId,
                    "Contrato cancelado: " + reason);
        }
        auditLog.record(ENTITY_TYPE, id, "CANCEL", Map.of("status", "ACTIVE"),
                Map.of("status", "CANCELED", "cancelReason", reason));
        return response(contract, true);
    }

    private LoanResponse response(LoanContract contract, boolean withSchedule) {
        return response(contract, installments.loanInstallments(List.of(contract.getId()))
                .getOrDefault(contract.getId(), List.of()), withSchedule);
    }

    /** Saldo devedor (RN-104), situação (RN-105), pago e próxima parcela, a partir das parcelas e dos lançamentos. */
    private static LoanResponse response(LoanContract contract, List<LoanInstallment> parcels, boolean withSchedule) {
        boolean canceled = contract.getStatus() == LoanContract.Status.CANCELED;
        List<LoanInstallment> open = parcels.stream()
                .filter(parcel -> !PAID.equals(parcel.status()) && !CANCELED.equals(parcel.status())).toList();
        List<LoanInstallment> paid = parcels.stream().filter(parcel -> PAID.equals(parcel.status())).toList();
        BigDecimal balance = canceled ? BigDecimal.ZERO : open.stream()
                .map(parcel -> parcel.principal() != null ? parcel.principal() : parcel.entryAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = parcels.stream().map(LoanInstallment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String status = canceled ? "CANCELED" : !parcels.isEmpty() && open.isEmpty() ? "PAID_OFF" : "ACTIVE";
        Optional<LoanInstallment> next = canceled ? Optional.empty() : open.stream().findFirst();
        return new LoanResponse(contract.getId(), contract.getName(), contract.getLender(),
                LoanResponse.money(contract.getPrincipalAmount()), contract.getSystem().name(),
                contract.getInterestRate() == null ? null
                        : contract.getInterestRate().setScale(6, RoundingMode.HALF_UP).toPlainString(),
                LoanResponse.money(contract.getInstallmentAmount()), contract.getTotalInstallments(),
                contract.getStartDate(), contract.getFirstDueDate(), contract.getCategoryId(), contract.getAccountId(),
                contract.getNotes(), status, LoanResponse.money(balance), LoanResponse.money(total),
                LoanResponse.money(total.subtract(contract.getPrincipalAmount())),
                LoanResponse.money(paid.stream().map(LoanInstallment::amount).reduce(BigDecimal.ZERO, BigDecimal::add)),
                paid.size(), next.map(LoanInstallment::dueDate).orElse(null),
                next.map(parcel -> LoanResponse.money(parcel.entryAmount())).orElse(null), contract.getCancelReason(),
                withSchedule ? parcels.stream().map(parcel -> new LoanResponse.Installment(parcel.number(),
                        parcel.dueDate(), LoanResponse.money(parcel.amount()), LoanResponse.money(parcel.principal()),
                        LoanResponse.money(parcel.interest()), parcel.entryId(), parcel.status())).toList() : null);
    }

    private static List<LoanSchedule.Row> schedule(Valid valid) {
        return LoanSchedule.of(valid.system(), valid.principal(), valid.rate(), valid.count(), valid.installmentAmount());
    }

    private static BigDecimal total(List<LoanSchedule.Row> rows) {
        return rows.stream().map(LoanSchedule.Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private record Valid(String name, String lender, BigDecimal principal, AmortizationSystem system, BigDecimal rate,
                         BigDecimal installmentAmount, int count, LocalDate startDate, LocalDate firstDueDate,
                         UUID categoryId, UUID accountId) {
    }

    /** As regras do contrato (§10.13): nome, valor, sistema e o que ele pede, parcelas, datas, categoria e conta. */
    private Valid validate(LoanCommand command) {
        Map<String, String> errors = new LinkedHashMap<>();
        String name = command.name() == null ? "" : command.name().strip();
        if (name.isEmpty()) {
            errors.put("name", "Informe o nome.");
        } else if (name.length() > 100) {
            errors.put("name", "Use no máximo 100 caracteres.");
        }
        String lender = blankToNull(command.lender());
        if (lender != null && lender.length() > 100) {
            errors.put("lender", "Use no máximo 100 caracteres.");
        }
        if (command.principal() == null || command.principal().signum() <= 0) {
            errors.put("principal", "O valor deve ser maior que zero.");
        }
        AmortizationSystem system = systemOf(command.system(), errors);
        BigDecimal rate = null;
        BigDecimal installmentAmount = null;
        if (system == AmortizationSystem.FIXED) {
            if (command.installmentAmount() == null || command.installmentAmount().signum() <= 0) {
                errors.put("installmentAmount", "Informe o valor da parcela.");
            } else {
                installmentAmount = command.installmentAmount().setScale(2, RoundingMode.HALF_UP);
            }
        } else if (system != null) {
            if (command.interestRate() == null) {
                errors.put("interestRate", "Informe a taxa ao mês.");
            } else if (command.interestRate().signum() < 0) {
                errors.put("interestRate", "A taxa não pode ser negativa.");
            } else if (command.interestRate().compareTo(MAX_RATE) > 0) {
                errors.put("interestRate", "Use a taxa ao mês em fração: 1,49% é 0,0149.");
            } else {
                rate = command.interestRate().setScale(6, RoundingMode.HALF_UP);
            }
        }
        Integer count = command.installmentCount();
        if (count == null || count < 1 || count > MAX_INSTALLMENTS) {
            errors.put("installmentCount", "Use de 1 a 480 parcelas.");
        }
        LocalDate today = tenantService.today(TenantContextHolder.require());
        LocalDate startDate = command.startDate() == null ? today : command.startDate();
        if (startDate.isAfter(today)) {
            errors.put("startDate", "A data do recebimento não pode estar no futuro.");
        }
        if (command.firstDueDate() == null) {
            errors.put("firstDueDate", "Informe o primeiro vencimento.");
        } else if (command.firstDueDate().isBefore(startDate)) {
            errors.put("firstDueDate", "O primeiro vencimento não pode ser antes do recebimento.");
        }
        checkCategory(command.categoryId(), errors);
        checkAccount(command.accountId(), errors);
        if (!errors.isEmpty()) {
            throw LoanException.invalid(errors);
        }
        return new Valid(name, lender, command.principal().setScale(2, RoundingMode.HALF_UP), system, rate,
                installmentAmount, count, startDate, command.firstDueDate(), command.categoryId(), command.accountId());
    }

    private static AmortizationSystem systemOf(String value, Map<String, String> errors) {
        try {
            return AmortizationSystem.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ex) {
            errors.put("system", "Escolha o sistema: Price, SAC ou parcela informada.");
            return null;
        }
    }

    private void checkCategory(UUID categoryId, Map<String, String> errors) {
        if (categoryId == null) {
            errors.put("categoryId", "Escolha a categoria.");
            return;
        }
        Optional<CategorySummary> category = categories.findForMovement(categoryId);
        if (category.isEmpty()) {
            errors.put("categoryId", "Categoria não encontrada.");
        } else if (!category.get().active()) {
            errors.put("categoryId", "Esta categoria está arquivada.");
        } else if (!category.get().type().equals("EXPENSE")) {
            errors.put("categoryId", "Escolha uma categoria de despesa.");
        }
    }

    private void checkAccount(UUID accountId, Map<String, String> errors) {
        if (accountId == null) {
            return;
        }
        Optional<AccountSummary> account = accounts.lockForMovement(accountId);
        if (account.isEmpty()) {
            errors.put("accountId", "Conta não encontrada.");
        } else if (!account.get().active()) {
            errors.put("accountId", "Esta conta está arquivada.");
        } else if (account.get().creditCard()) {
            errors.put("accountId", "Escolha uma conta que não seja cartão.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static Map<String, Object> snapshot(LoanContract contract) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", contract.getName());
        values.put("lender", contract.getLender());
        values.put("principal", LoanResponse.money(contract.getPrincipalAmount()));
        values.put("system", contract.getSystem().name());
        values.put("interestRate", contract.getInterestRate() == null ? null : contract.getInterestRate().toPlainString());
        values.put("installmentAmount", LoanResponse.money(contract.getInstallmentAmount()));
        values.put("installmentCount", contract.getTotalInstallments());
        values.put("startDate", contract.getStartDate().toString());
        values.put("firstDueDate", contract.getFirstDueDate().toString());
        values.put("categoryId", contract.getCategoryId());
        values.put("accountId", contract.getAccountId());
        return values;
    }
}
