package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.category.application.CategorySummary;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.FinancialTransactionRepository;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.TransactionSpecifications;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.TransactionTotalsQuery;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/** Interface pública do módulo de movimentações. Todas as operações valem para o tenant ativo (RLS). */
@Service
public class TransactionService {

    static final String ENTITY_TYPE = "TRANSACTION";
    static final int MAX_PAGE_SIZE = 100;
    /** A descrição do saldo inicial é sempre esta (RN-03). */
    static final String OPENING_BALANCE_DESCRIPTION = "Saldo inicial";
    /** Índice de um saldo inicial não cancelado por conta (V8). */
    private static final String OPENING_BALANCE_INDEX = "transactions_opening_balance_key";
    /** Recusa de transferência com cartão: o dinheiro só entra no cartão por "Pagar fatura" (decisão 79). */
    private static final String TRANSFER_WITH_CARD =
            "Transferências não usam cartão. Para pagar a fatura, use \"Pagar fatura\".";
    /** A menor parcela da compra no cartão (RN-32). */
    private static final BigDecimal MIN_INSTALLMENT = new BigDecimal("0.01");
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("date"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));

    private final FinancialTransactionRepository repository;
    private final TransactionTotalsQuery totalsQuery;
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final Clock clock;
    private final Settlements settlements;
    private final CardPurchases cardPurchases;

    private final PlanService plans;

    public TransactionService(FinancialTransactionRepository repository, TransactionTotalsQuery totalsQuery,
                              AccountService accountService, CategoryService categoryService,
                              TenantService tenantService, AuditLog auditLog, Clock clock, Settlements settlements,
                              CardPurchases cardPurchases, PlanService plans) {
        this.plans = plans;
        this.repository = repository;
        this.totalsQuery = totalsQuery;
        this.accountService = accountService;
        this.categoryService = categoryService;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
        this.clock = clock;
        this.settlements = settlements;
        this.cardPurchases = cardPurchases;
    }

    /**
     * Uma página das movimentações que atendem ao filtro, da mais recente para a mais antiga (no mesmo
     * dia, a criada por último primeiro), com os totais de receitas e despesas não canceladas de todas as
     * páginas. {@code page} negativa vira 0; {@code size} fica entre 1 e {@value #MAX_PAGE_SIZE}.
     */
    @Transactional(readOnly = true)
    public TransactionPage listTransactions(TransactionFilter filter, int page, int size) {
        int pageNumber = Math.max(page, 0);
        int pageSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        Set<UUID> settlementsOfCategory = filter.categoryId() == null ? Set.of()
                : settlements.settlingCategory(filter.categoryId());
        Page<FinancialTransaction> result = repository.findAll(
                specification(filter, filter.includeCanceled(), settlementsOfCategory),
                PageRequest.of(pageNumber, pageSize, NEWEST_FIRST));
        return new TransactionPage(responses(result.getContent()), pageNumber, pageSize, result.getTotalElements(),
                result.getTotalPages(), totals(filter, settlementsOfCategory));
    }

    /**
     * Totais de receitas e despesas não canceladas do filtro, em todas as páginas. Com filtro de categoria,
     * a quitação entra só com a parte daquela categoria (RN-17).
     */
    private TransactionPage.Totals totals(TransactionFilter filter, Set<UUID> settlementsOfCategory) {
        TransactionTotalsQuery.Sums sums = totalsQuery.sum(specification(filter, false, Set.of()));
        BigDecimal income = sums.income();
        BigDecimal expense = sums.expense();
        if (!settlementsOfCategory.isEmpty()) {
            TransactionFilter others = new TransactionFilter(filter.from(), filter.to(), filter.accountId(), null,
                    filter.type(), false);
            List<FinancialTransaction> matched = repository.findAll(specification(others, false, Set.of())
                    .and(TransactionSpecifications.idIn(settlementsOfCategory)));
            Map<UUID, BigDecimal> cash = settlements.categoryCash(
                    matched.stream().map(FinancialTransaction::getId).toList(), filter.categoryId());
            for (FinancialTransaction transaction : matched) {
                BigDecimal part = cash.getOrDefault(transaction.getId(), BigDecimal.ZERO);
                if (transaction.getType() == TransactionType.INCOME) {
                    income = income.add(part);
                } else if (transaction.getType() == TransactionType.EXPENSE) {
                    expense = expense.add(part);
                }
            }
        }
        return new TransactionPage.Totals(TransactionResponse.money(income), TransactionResponse.money(expense));
    }

    private static Specification<FinancialTransaction> specification(TransactionFilter filter, boolean includeCanceled,
                                                                     Set<UUID> settlementsOfCategory) {
        return TransactionSpecifications.matching(filter.from(), filter.to(), filter.accountId(), filter.categoryId(),
                filter.type(), includeCanceled, settlementsOfCategory);
    }

    /** Receitas e despesas não canceladas do período, os mesmos números de {@code totals} na lista. */
    public record PeriodTotals(BigDecimal income, BigDecimal expense) {
    }

    @Transactional(readOnly = true)
    public PeriodTotals totalsBetween(LocalDate from, LocalDate to) {
        TransactionTotalsQuery.Sums sums = totalsQuery.sum(
                specification(new TransactionFilter(from, to, null, null, null, false), false, Set.of()));
        return new PeriodTotals(sums.income(), sums.expense());
    }

    /**
     * Receitas e despesas não canceladas de cada dia do período, os mesmos números de {@link #totalsBetween}; só os
     * dias com movimentação (o Resumo, docs/architecture.md §10.21).
     */
    @Transactional(readOnly = true)
    public Map<LocalDate, PeriodTotals> totalsByDay(LocalDate from, LocalDate to) {
        Map<LocalDate, PeriodTotals> days = new HashMap<>();
        totalsQuery.sumByDay(specification(new TransactionFilter(from, to, null, null, null, false), false, Set.of()))
                .forEach((day, sums) -> days.put(day, new PeriodTotals(sums.income(), sums.expense())));
        return days;
    }

    /**
     * Despesas não canceladas do período por categoria (RN-17): a despesa com categoria soma o valor nela; a quitação
     * soma, em cada alocação, o valor em dinheiro (valor + juros − desconto) na categoria do lançamento quitado. O
     * pagamento de fatura é transferência e não entra; as compras no cartão entram pela categoria delas.
     */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> expensesByCategory(LocalDate from, LocalDate to) {
        List<FinancialTransaction> found = repository.findAll(specification(
                new TransactionFilter(from, to, null, null, TransactionType.EXPENSE, false), false, Set.of()));
        Map<UUID, BigDecimal> sums = new HashMap<>();
        List<UUID> settlementsInPeriod = new ArrayList<>();
        for (FinancialTransaction transaction : found) {
            if (transaction.getCategoryId() != null) {
                sums.merge(transaction.getCategoryId(), transaction.getAmount(), BigDecimal::add);
            } else {
                settlementsInPeriod.add(transaction.getId());
            }
        }
        settlements.allocationsOf(settlementsInPeriod).values().forEach(list -> list.stream()
                .filter(allocation -> allocation.entryCategoryId() != null)
                .forEach(allocation -> sums.merge(allocation.entryCategoryId(),
                        allocation.amount().add(allocation.interestAmount()).subtract(allocation.discountAmount()),
                        BigDecimal::add)));
        // O estorno desconta o gasto da categoria da compra no mês da sua data (RN-110).
        repository.findAll(specification(new TransactionFilter(from, to, null, null, TransactionType.REFUND, false),
                false, Set.of())).forEach(refund -> sums.merge(refund.getCategoryId(), refund.getAmount().negate(),
                BigDecimal::add));
        return sums;
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransaction(UUID id) {
        return response(repository.findById(id).orElseThrow(TransactionException::notFound));
    }

    /**
     * As movimentações como a API devolve, com as alocações das quitações e as faturas das compras no cartão, numa
     * consulta só de cada.
     */
    private List<TransactionResponse> responses(List<FinancialTransaction> transactions) {
        List<UUID> ids = transactions.stream().map(FinancialTransaction::getId).toList();
        Map<UUID, List<SettlementAllocation>> allocations = settlements.allocationsOf(ids);
        Map<UUID, CardPurchases.PurchaseInfo> purchases = cardPurchases.purchasesOf(ids);
        Map<UUID, BigDecimal> refunded = refundedAmounts(purchases.keySet());
        return transactions.stream()
                .map(t -> TransactionResponse.from(t, allocations.getOrDefault(t.getId(), List.of()),
                        purchases.get(t.getId()), refunded.get(t.getId())))
                .toList();
    }

    private TransactionResponse response(FinancialTransaction transaction) {
        return responses(List.of(transaction)).getFirst();
    }

    /** O já estornado de cada compra (RN-111); compra sem estorno fica com zero. */
    private Map<UUID, BigDecimal> refundedAmounts(Collection<UUID> purchaseIds) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        purchaseIds.forEach(id -> result.put(id, BigDecimal.ZERO.setScale(2)));
        if (!purchaseIds.isEmpty()) {
            repository.sumPostedRefunds(purchaseIds).forEach(row -> result.put((UUID) row[0], (BigDecimal) row[1]));
        }
        return result;
    }

    /**
     * Estorna parte ou toda uma compra no cartão (RN-110 a RN-112): cria a movimentação REFUND na conta do cartão, com
     * a categoria da compra, e o item negativo na fatura. A compra e a conta ficam travadas até o fim, para dois
     * estornos ao mesmo tempo não passarem do valor da compra.
     */
    @Transactional
    public TransactionResponse refund(UUID userId, UUID purchaseId, RefundCommand command) {
        plans.requirePro(ProFeature.CARD_ADVANCED);
        UUID tenantId = TenantContextHolder.require();
        FinancialTransaction purchase = findForUpdate(purchaseId);
        Map<UUID, Optional<AccountSummary>> accounts = lockAccounts(accountIdsOf(purchase));
        if (purchase.isCanceled()) {
            throw TransactionException.canceled();
        }
        if (purchase.getType() != TransactionType.EXPENSE || !isCard(accounts.get(purchase.getAccountId()))) {
            throw TransactionException.notRefundable();
        }
        requireActiveAccounts(purchase, accounts);
        LocalDate today = tenantService.today(tenantId);
        LocalDate date = command.date() == null ? today : command.date();
        BigDecimal left = purchase.getAmount().subtract(refundedAmounts(List.of(purchaseId)).get(purchaseId));
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.amount() == null || command.amount().signum() <= 0) {
            errors.put("amount", "O valor deve ser maior que zero.");
        } else if (scaled(command.amount()).compareTo(left) > 0) {
            errors.put("amount", "O estorno passa do valor da compra que falta estornar (" + Money.brl(left) + ").");
        }
        if (date.isBefore(purchase.getDate())) {
            errors.put("date", "O estorno não pode ser antes da compra.");
        } else if (date.isAfter(today)) {
            errors.put("date", "A data não pode estar no futuro.");
        }
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
        String description = command.description() == null || command.description().isBlank()
                ? refundDescription(purchase.getDescription()) : command.description().strip();
        FinancialTransaction refund = FinancialTransaction.refund(tenantId, userId, purchase, scaled(command.amount()),
                date, description);
        saveNow(refund);
        Map<String, Object> after = snapshot(refund);
        after.put("refundedTransactionId", purchaseId);
        cardPurchases.refunded(userId, new CardPurchases.RefundRecord(refund.getId(), purchaseId,
                refund.getAccountId(), refund.getAmount(), date));
        auditLog.record(ENTITY_TYPE, refund.getId(), "CREATE", null, after);
        return response(refund);
    }

    /**
     * Encargo no cartão (RN-114), pedido pelo módulo de cartões na transação em que ele põe o item na fatura escolhida:
     * despesa na conta do cartão, com as validações de sempre (categoria de despesa ativa, data até hoje), mas sem a
     * regra de em que fatura cai uma compra. Devolve o id da movimentação.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public UUID createCardCharge(UUID userId, UUID accountId, UUID categoryId, BigDecimal amount, LocalDate date,
                                 String description) {
        UUID tenantId = TenantContextHolder.require();
        TransactionCommand command = new TransactionCommand(TransactionType.EXPENSE, accountId, null, categoryId,
                amount, date, description, null, null, null);
        Map<UUID, Optional<AccountSummary>> accounts = lockAccounts(accountIdsOf(command));
        LocalDate valid = validate(tenantId, command, accounts, null, false);
        FinancialTransaction charge = FinancialTransaction.create(tenantId, userId, TransactionType.EXPENSE, accountId,
                null, categoryId, scaled(amount), valid, description, PaymentMethod.CREDIT_CARD, null);
        saveNow(charge);
        Map<String, Object> after = snapshot(charge);
        after.put("charge", true);
        auditLog.record(ENTITY_TYPE, charge.getId(), "CREATE", null, after);
        return charge.getId();
    }

    /**
     * O dinheiro do empréstimo que entrou na conta (RN-101), pedido pelo módulo de empréstimos na transação em que ele
     * grava o contrato: sem categoria e fora das receitas. A conta já foi conferida pelo contrato. Devolve o id.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public UUID createLoanDisbursement(UUID userId, UUID accountId, BigDecimal amount, LocalDate date,
                                       String description) {
        UUID tenantId = TenantContextHolder.require();
        lockAccounts(Stream.of(accountId));
        FinancialTransaction disbursement = FinancialTransaction.create(tenantId, userId,
                TransactionType.LOAN_DISBURSEMENT, accountId, null, null, scaled(amount), date,
                description.length() <= 255 ? description : description.substring(0, 255), null, null);
        saveNow(disbursement);
        auditLog.record(ENTITY_TYPE, disbursement.getId(), "CREATE", null, snapshot(disbursement));
        return disbursement.getId();
    }

    /** Cancela o recebimento junto com o contrato (RN-106), na transação de quem cancela o contrato. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void cancelLoanDisbursement(UUID id, UUID userId, String reason) {
        FinancialTransaction disbursement = findForUpdate(id);
        if (disbursement.isCanceled()) {
            return;
        }
        disbursement.cancel(clock.instant(), userId, reason);
        auditLog.record(ENTITY_TYPE, id, "CANCEL", Map.of("status", "POSTED"),
                Map.of("status", "CANCELED", "cancelReason", reason));
    }

    /** O recebimento do empréstimo só muda descrição e observações (RN-101): o resto segue o contrato. */
    private TransactionResponse updateDisbursement(FinancialTransaction disbursement, TransactionCommand command) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.type() != TransactionType.LOAN_DISBURSEMENT) {
            errors.put("type", "O tipo do recebimento não muda.");
        }
        if (!disbursement.getAccountId().equals(command.accountId())) {
            errors.put("accountId", "O recebimento segue o contrato do empréstimo.");
        }
        if (command.amount() == null || scaled(command.amount()).compareTo(disbursement.getAmount()) != 0) {
            errors.put("amount", "O recebimento segue o contrato do empréstimo.");
        }
        if (command.date() != null && !command.date().equals(disbursement.getDate())) {
            errors.put("date", "O recebimento segue o contrato do empréstimo.");
        }
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
        Map<String, Object> before = snapshot(disbursement);
        disbursement.describe(command.description(), command.notes());
        auditLog.record(ENTITY_TYPE, disbursement.getId(), "UPDATE", before, snapshot(disbursement));
        return response(disbursement);
    }

    /** "Estorno: {descrição da compra}", dentro dos 255 caracteres da descrição. */
    static String refundDescription(String purchaseDescription) {
        String text = "Estorno: " + purchaseDescription;
        return text.length() <= 255 ? text : text.substring(0, 255);
    }

    /**
     * Cria a movimentação de uma quitação (RN-15), pedida pelo módulo de lançamentos previstos na mesma
     * transação de banco em que ele grava as alocações: recebimento vira receita, pagamento vira despesa,
     * sem categoria, e o pagamento da fatura vira transferência para a conta do cartão (RN-96). As contas são
     * travadas e precisam estar ativas; a que paga ou recebe não é cartão; a data nunca fica no futuro. A auditoria da
     * criação leva as alocações (RN-70). Devolve o id da movimentação.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public UUID createSettlement(UUID userId, SettlementTransaction command) {
        UUID tenantId = TenantContextHolder.require();
        Map<String, String> errors = new LinkedHashMap<>();
        Map<UUID, Optional<AccountSummary>> accounts =
                lockAccounts(Stream.of(command.accountId(), command.destinationAccountId()));
        if (command.accountId() == null) {
            errors.put("accountId", "Escolha a conta.");
        } else if (isCard(accounts.get(command.accountId()))) {
            errors.put("accountId", "Escolha uma conta que não seja cartão.");
        } else {
            checkAccount("accountId", accounts.get(command.accountId()), errors);
        }
        if (command.destinationAccountId() != null) {
            checkAccount("destinationAccountId", accounts.get(command.destinationAccountId()), errors);
        }
        LocalDate today = tenantService.today(tenantId);
        LocalDate date = command.date() == null ? today : command.date();
        if (date.isAfter(today)) {
            errors.put("date", "A data não pode estar no futuro.");
        }
        PaymentMethod paymentMethod = paymentMethodOf(command.paymentMethod(), errors);
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
        TransactionType type = command.destinationAccountId() != null ? TransactionType.TRANSFER
                : command.receipt() ? TransactionType.INCOME : TransactionType.EXPENSE;
        FinancialTransaction transaction = FinancialTransaction.create(tenantId, userId, type, command.accountId(),
                command.destinationAccountId(), null, scaled(command.amount()), date, command.description(),
                paymentMethod, command.notes());
        saveNow(transaction);
        Map<String, Object> after = snapshot(transaction);
        after.put("allocations", command.allocations());
        auditLog.record(ENTITY_TYPE, transaction.getId(), "CREATE", null, after);
        return transaction.getId();
    }

    private static PaymentMethod paymentMethodOf(String name, Map<String, String> errors) {
        if (name == null) {
            return null;
        }
        try {
            return PaymentMethod.valueOf(name);
        } catch (IllegalArgumentException ex) {
            errors.put("paymentMethod", "Meio de pagamento inválido.");
            return null;
        }
    }

    /**
     * Registra uma receita, despesa, transferência ou o saldo inicial de uma conta (RN-03 a RN-07) e audita
     * a criação (RN-70). Um segundo saldo inicial não cancelado na mesma conta é recusado com 409. A despesa na
     * conta de um cartão é uma compra (RN-91): o meio de pagamento é o cartão, e ela é distribuída nas faturas; a
     * auditoria leva as parcelas e os meses das faturas.
     */
    @Transactional
    public TransactionResponse createTransaction(UUID userId, TransactionCommand command) {
        UUID tenantId = TenantContextHolder.require();
        Map<UUID, Optional<AccountSummary>> accounts = lockAccounts(accountIdsOf(command));
        LocalDate date = validate(tenantId, command, accounts, null, false);
        if (isOpening(command.type()) && repository.existsPostedOpening(command.accountId())) {
            throw TransactionException.openingAlreadyExists();
        }
        boolean purchase = isPurchase(command.type(), accounts.get(command.accountId()));
        FinancialTransaction transaction = FinancialTransaction.create(tenantId, userId, command.type(),
                command.accountId(), command.destinationAccountId(), command.categoryId(), scaled(command.amount()),
                date, descriptionOf(command), purchase ? PaymentMethod.CREDIT_CARD : command.paymentMethod(),
                command.notes());
        saveNow(transaction);
        Map<String, Object> after = snapshot(transaction);
        if (purchase) {
            CardPurchases.PurchaseInfo info = cardPurchases.purchased(userId, new CardPurchases.PurchaseRecord(
                    transaction.getId(), transaction.getAccountId(), transaction.getAmount(), date,
                    transaction.getDescription(), installmentsOf(command)));
            after.put("installmentCount", info.installmentCount());
            after.put("invoices", info.invoices().stream().map(Object::toString).toList());
        }
        auditLog.record(ENTITY_TYPE, transaction.getId(), "CREATE", null, after);
        return response(transaction);
    }

    /**
     * Movimentação vinda de um extrato: valor, data, tipo e contas formam o fingerprint e não mudam (RN-59).
     * Descrição, observações, categoria e meio de pagamento seguem as regras de sempre.
     */
    private static void keepImportedIdentity(FinancialTransaction transaction, TransactionCommand command) {
        if (!transaction.isImported()) {
            return;
        }
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.type() != transaction.getType()) {
            errors.put("type", "Veio de um extrato: o tipo não muda.");
        }
        if (!Objects.equals(command.accountId(), transaction.getAccountId())) {
            errors.put("accountId", "Veio de um extrato: a conta não muda.");
        }
        if (!Objects.equals(command.destinationAccountId(), transaction.getDestinationAccountId())) {
            errors.put("destinationAccountId", "Veio de um extrato: a conta de destino não muda.");
        }
        if (command.amount() == null || command.amount().compareTo(transaction.getAmount()) != 0) {
            errors.put("amount", "Veio de um extrato: o valor não muda.");
        }
        if (!transaction.getDate().equals(command.date())) {
            errors.put("date", "Veio de um extrato: a data não muda.");
        }
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
    }

    /** A despesa na conta de um cartão é uma compra no cartão (RN-91). */
    private static boolean isPurchase(TransactionType type, Optional<AccountSummary> account) {
        return type == TransactionType.EXPENSE && isCard(account);
    }

    private static boolean isCard(Optional<AccountSummary> account) {
        return account != null && account.isPresent() && account.get().creditCard();
    }

    private static int installmentsOf(TransactionCommand command) {
        return command.installmentCount() == null ? 1 : command.installmentCount();
    }

    /**
     * Substitui os dados da movimentação (RN-09, movimentação comum) e audita antes e depois (RN-70).
     * Cancelada não muda; se envolve conta arquivada, também não (RN-01). Manter a categoria atual,
     * mesmo arquivada, é aceito.
     */
    @Transactional
    public TransactionResponse updateTransaction(UUID id, TransactionCommand command) {
        FinancialTransaction transaction = findForUpdate(id);
        if (transaction.isCanceled()) {
            throw TransactionException.canceled();
        }
        if (transaction.getType() == TransactionType.REFUND) {
            return updateRefund(transaction, command);
        }
        if (transaction.getType() == TransactionType.LOAN_DISBURSEMENT) {
            return updateDisbursement(transaction, command);
        }
        keepImportedIdentity(transaction, command);
        Map<UUID, Optional<AccountSummary>> accounts = lockAccounts(
                Stream.concat(accountIdsOf(transaction), accountIdsOf(command)));
        requireActiveAccounts(transaction, accounts);
        boolean settlement = !settlements.allocationsOf(List.of(id)).isEmpty();
        LocalDate date = validate(transaction.getTenantId(), command, accounts, transaction, settlement);
        Map<String, Object> before = snapshot(transaction);
        boolean purchase = isPurchase(transaction.getType(), accounts.get(transaction.getAccountId()));
        transaction.update(command.type(), command.accountId(), command.destinationAccountId(), command.categoryId(),
                scaled(command.amount()), date, descriptionOf(command),
                purchase ? PaymentMethod.CREDIT_CARD : command.paymentMethod(), command.notes());
        auditLog.record(ENTITY_TYPE, id, "UPDATE", before, snapshot(transaction));
        return response(transaction);
    }

    /** O estorno só muda descrição e observações (RN-113): valor, data, conta e categoria vêm da compra. */
    private TransactionResponse updateRefund(FinancialTransaction refund, TransactionCommand command) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.type() != TransactionType.REFUND) {
            errors.put("type", "O tipo do estorno não muda.");
        }
        if (!refund.getAccountId().equals(command.accountId())) {
            errors.put("accountId", "O estorno não muda de conta.");
        }
        if (!Objects.equals(refund.getCategoryId(), command.categoryId())) {
            errors.put("categoryId", "A categoria do estorno é a da compra.");
        }
        if (command.amount() == null || scaled(command.amount()).compareTo(refund.getAmount()) != 0) {
            errors.put("amount", "O valor do estorno não muda. Cancele e estorne de novo.");
        }
        if (command.date() != null && !command.date().equals(refund.getDate())) {
            errors.put("date", "A data do estorno não muda. Cancele e estorne de novo.");
        }
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
        Map<String, Object> before = snapshot(refund);
        refund.describe(command.description(), command.notes());
        auditLog.record(ENTITY_TYPE, refund.getId(), "UPDATE", before, snapshot(refund));
        return response(refund);
    }

    /**
     * Cancela a movimentação: sai do saldo e dos totais, com data, autor e motivo, e não pode ser desfeito
     * (RN-08). Cancelar de novo é recusado; movimentação de conta arquivada também (RN-01). Se for uma
     * quitação, os lançamentos que ela quitou voltam a contar só com as outras quitações (RN-16).
     */
    @Transactional
    public TransactionResponse cancelTransaction(UUID id, UUID userId, String reason) {
        FinancialTransaction transaction = findForUpdate(id);
        if (transaction.isCanceled()) {
            throw TransactionException.alreadyCanceled();
        }
        if (transaction.getType() == TransactionType.LOAN_DISBURSEMENT) {
            throw TransactionException.fromLoan();
        }
        requireActiveAccounts(transaction, lockAccounts(accountIdsOf(transaction)));
        if (transaction.getType() == TransactionType.EXPENSE
                && refundedAmounts(List.of(id)).get(id).signum() > 0) {
            throw TransactionException.hasRefunds();
        }
        transaction.cancel(clock.instant(), userId, reason);
        // grava antes de recalcular os lançamentos e as faturas, para a movimentação já aparecer cancelada
        repository.flush();
        settlements.settlementCanceled(id);
        cardPurchases.purchaseCanceled(userId, id, reason);
        auditLog.record(ENTITY_TYPE, id, "CANCEL", Map.of("status", "POSTED"),
                Map.of("status", "CANCELED", "cancelReason", reason));
        return response(transaction);
    }

    private static boolean isOpening(TransactionType type) {
        return type == TransactionType.OPENING_BALANCE;
    }

    private static String descriptionOf(TransactionCommand command) {
        return isOpening(command.type()) ? OPENING_BALANCE_DESCRIPTION : command.description();
    }

    /**
     * Grava agora, para que o índice de um saldo inicial por conta responda dentro deste método: duas
     * requisições ao mesmo tempo passam pela checagem, e a segunda para no índice. O nome do índice aparece
     * na mensagem do PostgreSQL em qualquer idioma.
     */
    private void saveNow(FinancialTransaction transaction) {
        try {
            repository.saveAndFlush(transaction);
        } catch (DataIntegrityViolationException ex) {
            String message = ex.getMostSpecificCause().getMessage();
            if (message != null && message.contains(OPENING_BALANCE_INDEX)) {
                throw TransactionException.openingAlreadyExists();
            }
            throw ex;
        }
    }

    /** Para alterar: trava a linha, para que cliques duplos e abas paralelas decidam um de cada vez. */
    private FinancialTransaction findForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(TransactionException::notFound);
    }

    /** As contas que a movimentação já usa precisam estar ativas para ela mudar (RN-01). */
    private static void requireActiveAccounts(FinancialTransaction transaction,
                                              Map<UUID, Optional<AccountSummary>> accounts) {
        boolean archived = accountIdsOf(transaction).filter(Objects::nonNull)
                .map(accounts::get)
                .anyMatch(account -> account == null || account.isEmpty() || !account.get().active());
        if (archived) {
            throw TransactionException.archivedAccount();
        }
    }

    private static Stream<UUID> accountIdsOf(FinancialTransaction transaction) {
        return Stream.of(transaction.getAccountId(), transaction.getDestinationAccountId());
    }

    /** As contas que a movimentação usa: a de origem e, na transferência, a de destino. */
    private static Stream<UUID> accountIdsOf(TransactionCommand command) {
        return Stream.of(command.accountId(),
                command.type() == TransactionType.TRANSFER ? command.destinationAccountId() : null);
    }

    /**
     * Trava as contas (em ordem de id, para duas operações nunca travarem em ordens opostas) e devolve o
     * que se sabe de cada uma; vazio = não existe no tenant.
     */
    private Map<UUID, Optional<AccountSummary>> lockAccounts(Stream<UUID> ids) {
        Map<UUID, Optional<AccountSummary>> accounts = new LinkedHashMap<>();
        ids.filter(Objects::nonNull).distinct().sorted()
                .forEach(id -> accounts.put(id, accountService.lockForMovement(id)));
        return accounts;
    }

    /**
     * Confere a forma da movimentação, as contas, a categoria e a data, e devolve a data efetiva. Todos
     * os problemas vão juntos num 400 com erros por campo. {@code current} é a movimentação editada (nula
     * ao criar): a categoria que ela já usa pode continuar mesmo arquivada, e um saldo inicial não muda de
     * tipo nem de conta. Uma quitação ({@code settlement}) não tem categoria e só muda descrição, data, meio
     * de pagamento e observações (RN-09).
     */
    private LocalDate validate(UUID tenantId, TransactionCommand command, Map<UUID, Optional<AccountSummary>> accounts,
                               FinancialTransaction current, boolean settlement) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.type() == TransactionType.REFUND) {
            throw TransactionException.invalid(Map.of("type", "Para estornar, use \"Estornar\" na compra."));
        }
        if (command.type() == TransactionType.LOAN_DISBURSEMENT) {
            throw TransactionException.invalid(Map.of("type", "O recebimento de empréstimo vem do contrato."));
        }
        boolean transfer = command.type() == TransactionType.TRANSFER;
        UUID currentCategoryId = current == null ? null : current.getCategoryId();
        LocalDate today = tenantService.today(tenantId);
        LocalDate date = command.date() == null ? today : command.date();

        checkAccount("accountId", accounts.get(command.accountId()), errors);
        if (transfer) {
            if (command.destinationAccountId() == null) {
                errors.put("destinationAccountId", "Escolha a conta de destino.");
            } else if (command.destinationAccountId().equals(command.accountId())) {
                errors.put("destinationAccountId", "Escolha uma conta diferente da de origem.");
            } else {
                checkAccount("destinationAccountId", accounts.get(command.destinationAccountId()), errors);
            }
            if (command.categoryId() != null) {
                errors.put("categoryId", "Transferências não têm categoria.");
            }
        } else {
            if (command.destinationAccountId() != null) {
                errors.put("destinationAccountId", "Só transferências têm conta de destino.");
            }
            if (isOpening(command.type())) {
                checkOpeningShape(command, errors);
            } else if (settlement) {
                if (command.categoryId() != null) {
                    errors.put("categoryId", "A quitação não tem categoria.");
                }
            } else {
                checkCategory(command, currentCategoryId, errors);
            }
        }
        if (current != null) {
            checkOpeningIdentity(current, command, errors);
        }
        if (settlement) {
            checkSettlementIdentity(current, command, errors);
        } else {
            checkCardRules(command, accounts, current, date, errors);
        }

        if (date.isAfter(today)) {
            errors.put("date", "A data não pode estar no futuro.");
        }
        if (!errors.isEmpty()) {
            throw TransactionException.invalid(errors);
        }
        return date;
    }

    private static void checkAccount(String field, Optional<AccountSummary> account, Map<String, String> errors) {
        if (account == null || account.isEmpty()) {
            errors.put(field, "Conta não encontrada.");
        } else if (!account.get().active()) {
            errors.put(field, "Esta conta está arquivada.");
        }
    }

    /**
     * Tipo, conta e valor de uma quitação vêm dos lançamentos que ela quitou: não mudam pela edição (RN-09).
     * Para corrigir, cancela-se e registra-se de novo.
     */
    private static void checkSettlementIdentity(FinancialTransaction current, TransactionCommand command,
                                                Map<String, String> errors) {
        if (command.type() != current.getType()) {
            errors.put("type", "O tipo da quitação não muda.");
        }
        if (!current.getAccountId().equals(command.accountId())) {
            errors.put("accountId", "A conta da quitação não muda.");
        }
        if (scaled(command.amount()).compareTo(current.getAmount()) != 0) {
            errors.put("amount", "O valor da quitação não muda. Cancele e registre de novo.");
        }
        if (!Objects.equals(current.getDestinationAccountId(), command.destinationAccountId())) {
            errors.put("destinationAccountId", "A conta de destino da quitação não muda.");
        }
    }

    /**
     * O cartão só recebe compras (despesas) e o pagamento da fatura (decisão 79); a compra tem de 1 a 48 parcelas de
     * ao menos R$ 0,01 e o cartão como meio de pagamento; na compra, só descrição, categoria e observações mudam
     * (decisão 76); e uma movimentação que não é compra não passa para o cartão.
     */
    private void checkCardRules(TransactionCommand command, Map<UUID, Optional<AccountSummary>> accounts,
                                FinancialTransaction current, LocalDate date, Map<String, String> errors) {
        boolean originCard = isCard(accounts.get(command.accountId()));
        switch (command.type()) {
            case INCOME -> {
                if (originCard) {
                    errors.put("accountId", "Receitas não usam conta de cartão.");
                }
            }
            case OPENING_BALANCE -> {
                if (originCard) {
                    errors.put("accountId", "Cartão não tem saldo inicial.");
                }
            }
            case TRANSFER -> {
                if (originCard) {
                    errors.put("accountId", TRANSFER_WITH_CARD);
                }
                if (isCard(accounts.get(command.destinationAccountId()))) {
                    errors.put("destinationAccountId", TRANSFER_WITH_CARD);
                }
            }
            case EXPENSE -> {
                if (originCard) {
                    checkPurchaseShape(command, errors);
                }
            }
        }
        boolean wasPurchase = current != null && isPurchase(current.getType(), accounts.get(current.getAccountId()));
        if (wasPurchase) {
            checkPurchaseIdentity(current, command, date, errors);
        } else if (command.installmentCount() != null && !isPurchase(command.type(), accounts.get(command.accountId()))) {
            errors.put("installmentCount", "Parcelas só em compras no cartão.");
        } else if (current != null && isPurchase(command.type(), accounts.get(command.accountId()))) {
            errors.put("accountId", "Para lançar no cartão, registre uma nova despesa.");
        }
    }

    private static void checkPurchaseShape(TransactionCommand command, Map<String, String> errors) {
        if (command.paymentMethod() != null && command.paymentMethod() != PaymentMethod.CREDIT_CARD) {
            errors.put("paymentMethod", "Na compra no cartão, o meio de pagamento é o cartão.");
        }
        BigDecimal smallest = MIN_INSTALLMENT.multiply(BigDecimal.valueOf(installmentsOf(command)));
        if (command.amount() != null && command.amount().signum() > 0 && scaled(command.amount()).compareTo(smallest) < 0) {
            errors.put("amount", "Cada parcela ficaria abaixo de R$ 0,01.");
        }
    }

    /**
     * Valor, data, conta e parcelas da compra definem em que faturas ela caiu (RN-93): não mudam pela edição. Para
     * corrigir, cancela-se e lança-se de novo (decisão 76).
     */
    private void checkPurchaseIdentity(FinancialTransaction current, TransactionCommand command, LocalDate date,
                                       Map<String, String> errors) {
        if (command.type() != current.getType()) {
            errors.put("type", "O tipo da compra não muda.");
        }
        if (!current.getAccountId().equals(command.accountId())) {
            errors.put("accountId", "A conta da compra não muda.");
        }
        if (command.amount() != null && scaled(command.amount()).compareTo(current.getAmount()) != 0) {
            errors.put("amount", "O valor da compra não muda. Cancele e lance de novo.");
        }
        if (!date.equals(current.getDate())) {
            errors.put("date", "A data da compra não muda. Cancele e lance de novo.");
        }
        CardPurchases.PurchaseInfo info = cardPurchases.purchasesOf(List.of(current.getId())).get(current.getId());
        if (info != null && command.installmentCount() != null && command.installmentCount() != info.installmentCount()) {
            errors.put("installmentCount", "As parcelas não mudam. Cancele e lance de novo.");
        }
    }

    /** O saldo inicial não é receita nem despesa: sem categoria nem meio de pagamento (RN-03). */
    private static void checkOpeningShape(TransactionCommand command, Map<String, String> errors) {
        if (command.categoryId() != null) {
            errors.put("categoryId", "O saldo inicial não tem categoria.");
        }
        if (command.paymentMethod() != null) {
            errors.put("paymentMethod", "O saldo inicial não tem meio de pagamento.");
        }
    }

    /**
     * O saldo inicial não muda de tipo nem de conta, e nenhuma movimentação vira saldo inicial (RN-03):
     * assim a conta nunca fica com dois pontos de partida.
     */
    private static void checkOpeningIdentity(FinancialTransaction current, TransactionCommand command,
                                             Map<String, String> errors) {
        boolean wasOpening = isOpening(current.getType());
        boolean isOpening = isOpening(command.type());
        if (wasOpening && !isOpening) {
            errors.put("type", "O tipo do saldo inicial não muda.");
        } else if (!wasOpening && isOpening) {
            errors.put("type", "Uma movimentação não vira saldo inicial.");
        } else if (wasOpening && !current.getAccountId().equals(command.accountId())) {
            errors.putIfAbsent("accountId", "O saldo inicial não muda de conta.");
        }
    }

    /** Receita e despesa exigem categoria ativa do mesmo tipo (RN-06). */
    private void checkCategory(TransactionCommand command, UUID currentCategoryId, Map<String, String> errors) {
        if (command.categoryId() == null) {
            errors.put("categoryId", "Escolha a categoria.");
            return;
        }
        Optional<CategorySummary> category = categoryService.findForMovement(command.categoryId());
        if (category.isEmpty()) {
            errors.put("categoryId", "Categoria não encontrada.");
        } else if (!category.get().active() && !command.categoryId().equals(currentCategoryId)) {
            errors.put("categoryId", "Esta categoria está arquivada.");
        } else if (!category.get().type().equals(command.type().name())) {
            errors.put("categoryId", command.type() == TransactionType.INCOME
                    ? "Escolha uma categoria de receita."
                    : "Escolha uma categoria de despesa.");
        }
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Valores da movimentação para a auditoria (RN-70). */
    static Map<String, Object> snapshot(FinancialTransaction t) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("type", t.getType().name());
        values.put("accountId", t.getAccountId());
        values.put("destinationAccountId", t.getDestinationAccountId());
        values.put("categoryId", t.getCategoryId());
        values.put("amount", TransactionResponse.money(t.getAmount()));
        values.put("date", t.getDate().toString());
        values.put("description", t.getDescription());
        values.put("paymentMethod", t.getPaymentMethod() == null ? null : t.getPaymentMethod().name());
        values.put("notes", t.getNotes());
        return values;
    }
}
