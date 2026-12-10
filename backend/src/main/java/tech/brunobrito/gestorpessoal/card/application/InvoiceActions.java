package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.card.domain.CreditCard;
import tech.brunobrito.gestorpessoal.card.domain.Invoice;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceItem;
import tech.brunobrito.gestorpessoal.card.infrastructure.CreditCardRepository;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceItemRepository;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceRepository;
import tech.brunobrito.gestorpessoal.category.application.CategoryOption;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.schedule.application.InvoiceEntries;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/**
 * O que o usuário faz numa fatura além de pagar (docs/architecture.md §10.12): lançar um encargo (RN-114) e levar o
 * saldo para a fatura seguinte (RN-115, RN-116). Trava o cartão antes das faturas e as faturas antes dos lançamentos,
 * na mesma ordem das compras.
 */
@Service
public class InvoiceActions {

    private static final String DEFAULT_CHARGE_CATEGORY = "Impostos e taxas";
    private static final String FALLBACK_CHARGE_CATEGORY = "Outras despesas";

    private final CreditCardRepository cards;
    private final InvoiceRepository invoices;
    private final InvoiceItemRepository items;
    private final CardPurchaseBook purchases;
    private final InvoiceEntries entries;
    private final TransactionService transactions;
    private final CategoryService categories;
    private final TenantService tenantService;
    private final CreditCardService service;

    private final PlanService plans;

    InvoiceActions(CreditCardRepository cards, InvoiceRepository invoices, InvoiceItemRepository items,
                   CardPurchaseBook purchases, InvoiceEntries entries, TransactionService transactions,
                   CategoryService categories, TenantService tenantService, CreditCardService service, PlanService plans) {
        this.plans = plans;
        this.cards = cards;
        this.invoices = invoices;
        this.items = items;
        this.purchases = purchases;
        this.entries = entries;
        this.transactions = transactions;
        this.categories = categories;
        this.tenantService = tenantService;
        this.service = service;
    }

    /** Encargo na fatura escolhida (aberta ou fechada, nunca paga): despesa no cartão e item CHARGE (RN-114). */
    @Transactional
    public InvoiceResponse charge(UUID userId, UUID cardId, String month, ChargeCommand command) {
        plans.requirePro(ProFeature.CARD_ADVANCED);
        UUID tenantId = TenantContextHolder.require();
        CreditCard card = cards.findByIdForUpdate(cardId).orElseThrow(CardException::notFound);
        YearMonth target = parse(month);
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.description() == null || command.description().isBlank()) {
            errors.put("description", "Informe a descrição.");
        }
        if (command.amount() == null || command.amount().signum() <= 0) {
            errors.put("amount", "O valor deve ser maior que zero.");
        }
        if (!errors.isEmpty()) {
            throw CardException.invalid(errors);
        }
        Invoice invoice = purchases.invoicesFor(tenantId, card, List.of(target)).getFirst();
        if (settled(invoice)) {
            throw CardException.paidForCharge(InvoiceMonths.label(target));
        }
        UUID charge = transactions.createCardCharge(userId, card.getAccountId(), command.categoryId(),
                command.amount(), command.date(), command.description().strip());
        items.save(InvoiceItem.charge(tenantId, invoice.getId(), charge, scaled(command.amount())));
        items.flush();
        purchases.follow(userId, card, purchases.totals(List.of(invoice)));
        return service.invoice(cardId, month);
    }

    /**
     * Leva o saldo (total − pago) da fatura fechada para a seguinte, como o par CARRYOVER; juros e IOF, quando há saldo a
     * pagar, viram encargos na seguinte (RN-115, RN-116).
     */
    @Transactional
    public InvoiceResponse carryOver(UUID userId, UUID cardId, String month, BigDecimal interest, BigDecimal iof) {
        plans.requirePro(ProFeature.CARD_ADVANCED);
        UUID tenantId = TenantContextHolder.require();
        CreditCard card = cards.findByIdForUpdate(cardId).orElseThrow(CardException::notFound);
        YearMonth source = parse(month);
        Invoice invoice = invoices.findByCreditCardIdAndReferenceMonth(cardId, source.atDay(1))
                .map(found -> invoices.findAllByIdInForUpdate(List.of(found.getId())).getFirst())
                .orElseThrow(CardException::invoiceNotFound);
        LocalDate today = tenantService.today(tenantId);
        if (today.isBefore(invoice.getClosingDate())) {
            throw CardException.stillOpen(InvoiceMonths.label(source));
        }
        InvoiceEntries.InvoicePayment payment = entries.paymentsOf(List.of(invoice.getId())).get(invoice.getId());
        BigDecimal paid = payment == null ? BigDecimal.ZERO.setScale(2) : payment.paid();
        BigDecimal balance = invoice.getTotalAmount().subtract(paid);
        if (balance.signum() == 0) {
            throw CardException.nothingToCarry(InvoiceMonths.label(source));
        }
        Map<String, String> errors = new LinkedHashMap<>();
        checkFee("interest", interest, balance, errors);
        checkFee("iof", iof, balance, errors);
        if (!errors.isEmpty()) {
            throw CardException.invalid(errors);
        }
        Invoice next = purchases.invoicesFor(tenantId, card, List.of(source.plusMonths(1))).getFirst();
        if (settled(next)) {
            throw CardException.nextPaid(InvoiceMonths.label(next.getMonth()));
        }
        items.save(InvoiceItem.carryover(tenantId, invoice.getId(), next.getId(), balance.negate()));
        items.save(InvoiceItem.carryover(tenantId, next.getId(), invoice.getId(), balance));
        UUID category = chargeCategory();
        addFee(userId, tenantId, card, next, category, interest, today, "Juros do rotativo");
        addFee(userId, tenantId, card, next, category, iof, today, "IOF do rotativo");
        items.flush();
        purchases.follow(userId, card, purchases.totals(List.of(invoice, next)));
        return service.invoice(cardId, month);
    }

    private static void checkFee(String field, BigDecimal value, BigDecimal balance, Map<String, String> errors) {
        if (value == null || value.signum() == 0) {
            return;
        }
        if (value.signum() < 0) {
            errors.put(field, "O valor não pode ser negativo.");
        } else if (balance.signum() < 0) {
            errors.put(field, "Juros e IOF só quando há saldo a pagar.");
        }
    }

    private void addFee(UUID userId, UUID tenantId, CreditCard card, Invoice next, UUID category, BigDecimal value,
                        LocalDate today, String description) {
        if (value == null || value.signum() == 0) {
            return;
        }
        UUID charge = transactions.createCardCharge(userId, card.getAccountId(), category, value, today, description);
        items.save(InvoiceItem.charge(tenantId, next.getId(), charge, scaled(value)));
    }

    /** "Impostos e taxas" ou, se arquivada, "Outras despesas": a categoria dos juros e do IOF do rotativo (RN-116). */
    private UUID chargeCategory() {
        List<CategoryOption> active = categories.activeOptions().stream()
                .filter(option -> option.type().equals("EXPENSE")).toList();
        return active.stream().filter(option -> option.name().equals(DEFAULT_CHARGE_CATEGORY)).findFirst()
                .or(() -> active.stream().filter(option -> option.name().equals(FALLBACK_CHARGE_CATEGORY)).findFirst())
                .or(() -> active.stream().findFirst())
                .map(CategoryOption::id)
                .orElseThrow(() -> CardException.invalid(Map.of("interest", "Crie uma categoria de despesa antes.")));
    }

    private boolean settled(Invoice invoice) {
        InvoiceEntries.InvoicePayment payment = entries.paymentsOf(List.of(invoice.getId())).get(invoice.getId());
        return payment != null && payment.settled();
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw CardException.invoiceNotFound();
        }
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
