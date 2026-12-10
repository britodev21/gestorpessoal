package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountResponse;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.card.domain.CreditCard;
import tech.brunobrito.gestorpessoal.card.domain.Invoice;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceItem;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceItemKind;
import tech.brunobrito.gestorpessoal.card.infrastructure.CreditCardRepository;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceItemRepository;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceRepository;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentService;
import tech.brunobrito.gestorpessoal.schedule.application.InvoiceEntries;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionQueries;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionSummary;

/** Interface pública do módulo de cartões: cadastro, edição, consulta e faturas (docs/architecture.md §10.6). */
@Service
public class CreditCardService {

    static final String ENTITY_TYPE = "CREDIT_CARD";

    private final CreditCardRepository cards;
    private final InvoiceRepository invoices;
    private final InvoiceItemRepository items;
    private final InvoiceBook book;
    private final InvoiceEntries entries;
    private final AccountService accounts;
    private final InstallmentService installments;
    private final TransactionQueries transactions;
    private final TenantService tenantService;
    private final AuditLog auditLog;

    public CreditCardService(CreditCardRepository cards, InvoiceRepository invoices, InvoiceItemRepository items,
                             InvoiceBook book, InvoiceEntries entries, AccountService accounts,
                             InstallmentService installments, TransactionQueries transactions,
                             TenantService tenantService, AuditLog auditLog) {
        this.cards = cards;
        this.invoices = invoices;
        this.items = items;
        this.installments = installments;
        this.transactions = transactions;
        this.book = book;
        this.entries = entries;
        this.accounts = accounts;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
    }

    /** Os cartões, ativos e arquivados, pelo nome, com o disponível e a fatura atual. */
    @Transactional(readOnly = true)
    public List<CreditCardResponse> list() {
        Map<UUID, CreditCard> byAccount = cards.findAll().stream()
                .collect(Collectors.toMap(CreditCard::getAccountId, Function.identity()));
        LocalDate today = today();
        return accounts.listAccounts().stream()
                .filter(account -> byAccount.containsKey(account.id()))
                .map(account -> response(byAccount.get(account.id()), account, today, null))
                .toList();
    }

    /** Um cartão, com as faturas do mês mais novo ao mais antigo. */
    @Transactional(readOnly = true)
    public CreditCardResponse get(UUID id) {
        CreditCard card = cards.findById(id).orElseThrow(CardException::notFound);
        LocalDate today = today();
        List<InvoiceResponse> list = book.views(invoices.findByCreditCardIdOrderByReferenceMonthDesc(id), today);
        return response(card, accounts.getAccount(card.getAccountId()), today, list);
    }

    /** Cria a conta do cartão e o cartão numa transação só (RN-90) e audita a criação (RN-70). */
    @Transactional
    public CreditCardResponse create(CreditCardCommand command) {
        UUID tenantId = TenantContextHolder.require();
        UUID accountId = accounts.createCardAccount(command.name());
        CreditCard card = cards.saveAndFlush(CreditCard.create(tenantId, accountId, command.brand(),
                scaled(command.creditLimit()), command.closingDay(), command.dueDay()));
        auditLog.record(ENTITY_TYPE, card.getId(), "CREATE", null, snapshot(card, command.name()));
        return response(card, accounts.getAccount(accountId), today(), null);
    }

    /**
     * Altera nome, bandeira, limite e dias e audita antes e depois (RN-70). Os dias novos valem só para as faturas
     * criadas depois (decisão 80); o nome novo vale também para os lançamentos das faturas que já existem.
     */
    @Transactional
    public CreditCardResponse update(UUID id, CreditCardCommand command) {
        CreditCard card = cards.findByIdForUpdate(id).orElseThrow(CardException::notFound);
        String oldName = accounts.getAccount(card.getAccountId()).name();
        Map<String, Object> before = snapshot(card, oldName);
        accounts.renameCardAccount(card.getAccountId(), command.name());
        card.update(command.brand(), scaled(command.creditLimit()), command.closingDay(), command.dueDay());
        if (!oldName.equals(command.name())) {
            entries.rename(invoices.findByCreditCardIdOrderByReferenceMonthDesc(id).stream()
                    .collect(Collectors.toMap(Invoice::getId,
                            invoice -> InvoiceBook.entryDescription(command.name(), invoice.getMonth()))));
        }
        auditLog.record(ENTITY_TYPE, id, "UPDATE", before, snapshot(card, command.name()));
        return response(card, accounts.getAccount(card.getAccountId()), today(), null);
    }

    /** A fatura de um mês ("aaaa-mm") do cartão, com os itens; mês sem fatura ou inválido dá 404. */
    @Transactional(readOnly = true)
    public InvoiceResponse invoice(UUID cardId, String month) {
        cards.findById(cardId).orElseThrow(CardException::notFound);
        Invoice invoice = invoices.findByCreditCardIdAndReferenceMonth(cardId, parse(month).atDay(1))
                .orElseThrow(CardException::invoiceNotFound);
        List<InvoiceResponse.Item> list = itemsOf(invoice);
        return book.views(List.of(invoice), today()).getFirst().withItems(list, byCategory(list));
    }

    /**
     * Os itens da fatura com a movimentação como ela está agora (descrição e categoria editáveis, RN-09), pela data;
     * os de movimentações canceladas vêm marcados e não entram no total (RN-98). O saldo levado (RN-115) vem com a
     * data de fechamento da fatura de onde saiu e a descrição do par.
     */
    private List<InvoiceResponse.Item> itemsOf(Invoice invoice) {
        List<InvoiceItem> found = items.findByInvoiceIdIn(List.of(invoice.getId()));
        Map<UUID, TransactionSummary> movements = transactions.summaries(found.stream()
                .map(InvoiceItem::getTransactionId).filter(Objects::nonNull).distinct().toList());
        Map<UUID, InstallmentService.InstallmentPosition> positions = installments.positionsOf(found.stream()
                .map(InvoiceItem::getInstallmentId).filter(Objects::nonNull).toList());
        Map<UUID, Invoice> related = invoices.findAllById(found.stream().map(InvoiceItem::getRelatedInvoiceId)
                .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Invoice::getId, Function.identity()));
        return found.stream()
                .map(item -> item.getKind() == InvoiceItemKind.CARRYOVER
                        ? carryover(invoice, item, related.get(item.getRelatedInvoiceId()))
                        : movement(item, movements.get(item.getTransactionId()), item.getInstallmentId() == null
                                ? new InstallmentService.InstallmentPosition(1, 1)
                                : positions.get(item.getInstallmentId())))
                .sorted(Comparator.comparing(InvoiceResponse.Item::date)
                        .thenComparing(InvoiceResponse.Item::description))
                .toList();
    }

    private static InvoiceResponse.Item movement(InvoiceItem item, TransactionSummary movement,
                                                 InstallmentService.InstallmentPosition position) {
        return new InvoiceResponse.Item(item.getTransactionId(), item.getKind(), movement.date(),
                movement.description(), movement.categoryId(), position.number(), position.count(),
                CreditCardResponse.money(item.getAmount()), movement.canceled());
    }

    /** "Saldo da fatura de fevereiro/2027" na fatura que recebe; "Saldo levado para a fatura de março/2027" na outra. */
    private static InvoiceResponse.Item carryover(Invoice invoice, InvoiceItem item, Invoice other) {
        boolean incoming = other.getMonth().isBefore(invoice.getMonth());
        String description = incoming
                ? "Saldo da fatura de " + InvoiceMonths.label(other.getMonth())
                : "Saldo levado para a fatura de " + InvoiceMonths.label(other.getMonth());
        LocalDate date = incoming ? other.getClosingDate() : invoice.getClosingDate();
        return new InvoiceResponse.Item(null, InvoiceItemKind.CARRYOVER, date, description, null, null, null,
                CreditCardResponse.money(item.getAmount()), false);
    }

    /** Soma por categoria dos itens que contam (compras, encargos e estornos não cancelados), do maior ao menor. */
    private static List<InvoiceResponse.CategoryTotal> byCategory(List<InvoiceResponse.Item> list) {
        Map<UUID, BigDecimal> sums = new LinkedHashMap<>();
        list.stream().filter(item -> item.categoryId() != null && !item.canceled())
                .forEach(item -> sums.merge(item.categoryId(), new BigDecimal(item.amount()), BigDecimal::add));
        return sums.entrySet().stream()
                .sorted(Map.Entry.<UUID, BigDecimal>comparingByValue().reversed())
                .map(entry -> new InvoiceResponse.CategoryTotal(entry.getKey(), CreditCardResponse.money(entry.getValue())))
                .toList();
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw CardException.invoiceNotFound();
        }
    }

    private CreditCardResponse response(CreditCard card, AccountResponse account, LocalDate today,
                                        List<InvoiceResponse> list) {
        BigDecimal available = card.getCreditLimit().add(new BigDecimal(account.balance()));
        return new CreditCardResponse(card.getId(), card.getAccountId(), account.name(), card.getBrand(),
                CreditCardResponse.money(card.getCreditLimit()), CreditCardResponse.money(available),
                card.getClosingDay(), card.getDueDay(), account.active(), book.current(card, today), list);
    }

    private LocalDate today() {
        return tenantService.today(TenantContextHolder.require());
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Valores do cartão para a auditoria (RN-70). */
    private static Map<String, Object> snapshot(CreditCard card, String name) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", name);
        values.put("brand", card.getBrand().name());
        values.put("creditLimit", CreditCardResponse.money(card.getCreditLimit()));
        values.put("closingDay", card.getClosingDay());
        values.put("dueDay", card.getDueDay());
        return values;
    }
}
