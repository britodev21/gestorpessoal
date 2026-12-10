package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.card.domain.CreditCard;
import tech.brunobrito.gestorpessoal.card.domain.Invoice;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceCalendar;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceStatus;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceRepository;
import tech.brunobrito.gestorpessoal.schedule.application.InvoiceEntries;
import tech.brunobrito.gestorpessoal.schedule.application.InvoiceEntries.InvoicePayment;

/**
 * Regras das faturas usadas pelo cadastro e pelas compras: em que mês cai uma compra (RN-93), a fatura atual e como
 * a fatura aparece na API (RN-99). Depende só do repositório de faturas e de {@link InvoiceEntries}.
 */
@Component
class InvoiceBook {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final InvoiceRepository invoices;
    private final InvoiceEntries entries;

    InvoiceBook(InvoiceRepository invoices, InvoiceEntries entries) {
        this.invoices = invoices;
        this.entries = entries;
    }

    /**
     * O mês da fatura em que cai uma compra na data: a primeira que fecha depois dela. Usa o fechamento gravado da
     * fatura que já existe e, para as que não existem, o calculado com os dias atuais (decisão 80).
     */
    YearMonth monthFor(CreditCard card, LocalDate purchase) {
        YearMonth first = YearMonth.from(purchase);
        List<LocalDate> candidates = List.of(first.atDay(1), first.plusMonths(1).atDay(1), first.plusMonths(2).atDay(1));
        Map<YearMonth, LocalDate> stored = invoices.findByCreditCardIdAndReferenceMonthIn(card.getId(), candidates)
                .stream().collect(Collectors.toMap(Invoice::getMonth, Invoice::getClosingDate));
        return InvoiceCalendar.firstMonth(purchase,
                month -> stored.containsKey(month) ? stored.get(month) : closingOf(card, month));
    }

    static LocalDate closingOf(CreditCard card, YearMonth month) {
        return InvoiceCalendar.closingDate(month, card.getClosingDay(), card.getDueDay());
    }

    static LocalDate dueOf(CreditCard card, YearMonth month) {
        return InvoiceCalendar.dueDate(month, card.getDueDay());
    }

    /** A fatura em que cairia uma compra feita hoje; vazia e sem lançamento enquanto não existe. */
    InvoiceResponse current(CreditCard card, LocalDate today) {
        YearMonth month = monthFor(card, today);
        return invoices.findByCreditCardIdAndReferenceMonth(card.getId(), month.atDay(1))
                .map(invoice -> views(List.of(invoice), today).getFirst())
                .orElseGet(() -> {
                    LocalDate closing = closingOf(card, month);
                    LocalDate due = dueOf(card, month);
                    return new InvoiceResponse(month.toString(), closing, due, money(ZERO), money(ZERO), money(ZERO),
                            money(ZERO), InvoiceStatus.of(today, closing, due, ZERO, ZERO), null, null, null);
                });
    }

    /** As faturas como a API devolve, sem os itens, na mesma ordem. */
    List<InvoiceResponse> views(List<Invoice> list, LocalDate today) {
        Map<UUID, InvoicePayment> payments = entries.paymentsOf(list.stream().map(Invoice::getId).toList());
        return list.stream().map(invoice -> view(invoice, payments.get(invoice.getId()), today)).toList();
    }

    private static InvoiceResponse view(Invoice invoice, InvoicePayment payment, LocalDate today) {
        BigDecimal paid = payment == null ? ZERO : payment.paid();
        BigDecimal remaining = invoice.getTotalAmount().subtract(paid).max(ZERO);
        BigDecimal credit = paid.subtract(invoice.getTotalAmount()).max(ZERO);
        return new InvoiceResponse(invoice.getMonth().toString(), invoice.getClosingDate(), invoice.getDueDate(),
                money(invoice.getTotalAmount()), money(paid), money(remaining), money(credit),
                InvoiceStatus.of(today, invoice.getClosingDate(), invoice.getDueDate(), remaining, paid),
                payment == null ? null : payment.entryId(), null, null);
    }

    /** Descrição do lançamento a pagar da fatura: "Fatura Nubank — março/2027" (§12 item 82). */
    static String entryDescription(String cardName, YearMonth month) {
        return "Fatura " + cardName + " — " + InvoiceMonths.label(month);
    }

    static String money(BigDecimal value) {
        return CreditCardResponse.money(value);
    }
}
