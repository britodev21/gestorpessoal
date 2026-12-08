package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.category.application.CategorySummary;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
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
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final Clock clock;

    public ScheduleService(ScheduledEntryRepository repository, PaymentAllocationRepository allocations,
                           TransactionQueries transactionQueries, EntryBalances balances,
                           AccountService accountService, CategoryService categoryService,
                           TenantService tenantService, AuditLog auditLog, Clock clock) {
        this.repository = repository;
        this.allocations = allocations;
        this.transactionQueries = transactionQueries;
        this.balances = balances;
        this.accountService = accountService;
        this.categoryService = categoryService;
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
        Map<UUID, BigDecimal> paid = balances.paidAmounts(result.getContent().stream().map(ScheduledEntry::getId).toList());
        List<EntryResponse> items = result.getContent().stream()
                .map(entry -> EntryResponse.from(entry, paid.get(entry.getId()), today, null))
                .toList();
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
        return candidates.stream()
                .filter(entry -> entry.getAmount().subtract(paid.get(entry.getId())).compareTo(wanted) == 0)
                .map(entry -> EntryResponse.from(entry, paid.get(entry.getId()), today, null))
                .toList();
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
        checkCategory(command.categoryId(), direction, current == null ? null : current.getCategoryId(), errors);
        if (command.accountId() != null) {
            checkAccount(command.accountId(), current == null ? null : current.getAccountId(), errors);
        }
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

    /** A categoria tem o tipo da direção: a pagar → despesa; a receber → receita (RN-18). */
    private void checkCategory(UUID categoryId, EntryDirection direction, UUID currentCategoryId,
                               Map<String, String> errors) {
        Optional<CategorySummary> category = categoryService.findForMovement(categoryId);
        String expected = direction == EntryDirection.OUT ? "EXPENSE" : "INCOME";
        if (category.isEmpty()) {
            errors.put("categoryId", "Categoria não encontrada.");
        } else if (!category.get().active() && !categoryId.equals(currentCategoryId)) {
            errors.put("categoryId", "Esta categoria está arquivada.");
        } else if (!category.get().type().equals(expected)) {
            errors.put("categoryId", direction == EntryDirection.OUT
                    ? "Escolha uma categoria de despesa."
                    : "Escolha uma categoria de receita.");
        }
    }

    private void checkAccount(UUID accountId, UUID currentAccountId, Map<String, String> errors) {
        Optional<AccountSummary> account = accountService.lockForMovement(accountId);
        if (account.isEmpty()) {
            errors.put("accountId", "Conta não encontrada.");
        } else if (!account.get().active() && !accountId.equals(currentAccountId)) {
            errors.put("accountId", "Esta conta está arquivada.");
        }
    }

    private EntryResponse response(ScheduledEntry entry, List<EntrySettlement> settlements) {
        BigDecimal paid = balances.paidAmounts(List.of(entry.getId())).get(entry.getId());
        return EntryResponse.from(entry, paid, today(), settlements);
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
