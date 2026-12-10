package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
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
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.transaction.application.CardPurchases;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionQueries;

/**
 * As compras no cartão nas faturas (RN-91 a RN-98), pedidas pelo módulo de movimentações na transação em que ele
 * grava a compra. Trava o cartão antes das faturas, e as faturas antes dos lançamentos delas; a quitação só trava
 * os lançamentos, então ninguém espera em ordem invertida.
 */
@Component
class CardPurchaseBook implements CardPurchases {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final CreditCardRepository cards;
    private final InvoiceRepository invoices;
    private final InvoiceItemRepository items;
    private final InvoiceBook book;
    private final InvoiceEntries entries;
    private final InstallmentService installments;
    private final TransactionQueries transactions;
    private final AccountService accounts;

    CardPurchaseBook(CreditCardRepository cards, InvoiceRepository invoices, InvoiceItemRepository items,
                     InvoiceBook book, InvoiceEntries entries, InstallmentService installments,
                     TransactionQueries transactions, AccountService accounts) {
        this.cards = cards;
        this.invoices = invoices;
        this.items = items;
        this.book = book;
        this.entries = entries;
        this.installments = installments;
        this.transactions = transactions;
        this.accounts = accounts;
    }

    /**
     * À vista: um item na primeira fatura que fecha depois da compra. Parcelada: um plano e um item por parcela, a
     * parcela k k−1 faturas depois da primeira (RN-93, RN-95). As faturas que faltam são criadas, e os totais e os
     * lançamentos delas, recalculados (RN-94).
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PurchaseInfo purchased(UUID userId, PurchaseRecord purchase) {
        UUID tenantId = TenantContextHolder.require();
        CreditCard card = cards.findByAccountIdForUpdate(purchase.accountId())
                .orElseThrow(() -> new IllegalStateException("Conta sem cartão: " + purchase.accountId()));
        YearMonth first = book.monthFor(card, purchase.date());
        List<YearMonth> months = IntStream.range(0, purchase.installmentCount()).mapToObj(first::plusMonths).toList();
        List<Invoice> monthInvoices = invoicesFor(tenantId, card, months);
        refusePaid(monthInvoices);

        if (purchase.installmentCount() == 1) {
            items.save(InvoiceItem.create(tenantId, monthInvoices.getFirst().getId(), purchase.transactionId(), null,
                    purchase.amount()));
        } else {
            List<InstallmentService.CardInstallment> parts = installments.createCardPlan(userId,
                    purchase.transactionId(), purchase.description(), purchase.amount(),
                    monthInvoices.stream().map(Invoice::getDueDate).toList());
            for (InstallmentService.CardInstallment part : parts) {
                items.save(InvoiceItem.create(tenantId, monthInvoices.get(part.number() - 1).getId(),
                        purchase.transactionId(), part.id(), part.amount()));
            }
        }
        items.flush();
        follow(userId, card, totals(monthInvoices));
        return new PurchaseInfo(card.getId(), purchase.installmentCount(), months);
    }

    /**
     * Os itens da compra cancelada deixam de contar: os totais são recalculados e nenhum fica abaixo do já pago na
     * fatura (RN-97); o plano de parcelas é cancelado com "Compra cancelada: {motivo}" (RN-98).
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void purchaseCanceled(UUID userId, UUID transactionId, String reason) {
        List<InvoiceItem> found = items.findByTransactionIdIn(List.of(transactionId));
        if (found.isEmpty()) {
            return;
        }
        List<UUID> invoiceIds = found.stream().map(InvoiceItem::getInvoiceId).distinct().toList();
        UUID cardId = invoices.findAllById(invoiceIds).getFirst().getCreditCardId();
        CreditCard card = cards.findByIdForUpdate(cardId)
                .orElseThrow(() -> new IllegalStateException("Fatura sem cartão: " + cardId));
        Map<Invoice, BigDecimal> totals = totals(invoices.findAllByIdInForUpdate(invoiceIds));
        Map<UUID, InvoiceEntries.InvoicePayment> payments = entries.paymentsOf(invoiceIds);
        totals.forEach((invoice, total) -> {
            InvoiceEntries.InvoicePayment payment = payments.get(invoice.getId());
            if (payment != null && total.compareTo(payment.paid()) < 0) {
                throw CardException.belowPaid(InvoiceMonths.label(invoice.getMonth()));
            }
        });
        installments.cancelCardPlan(transactionId, "Compra cancelada: " + reason);
        follow(userId, card, totals);
    }

    /**
     * O estorno vira item negativo na fatura em que cairia uma compra na data dele; se ela já tem algum pagamento, na
     * primeira seguinte sem pagamento (RN-112). A fatura pode ficar com crédito (total negativo).
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void refunded(UUID userId, RefundRecord refund) {
        UUID tenantId = TenantContextHolder.require();
        CreditCard card = cards.findByAccountIdForUpdate(refund.accountId())
                .orElseThrow(() -> new IllegalStateException("Conta sem cartão: " + refund.accountId()));
        YearMonth month = book.monthFor(card, refund.date());
        Invoice target = invoicesFor(tenantId, card, List.of(month)).getFirst();
        while (hasPayment(target)) {
            month = month.plusMonths(1);
            target = invoicesFor(tenantId, card, List.of(month)).getFirst();
        }
        items.save(InvoiceItem.refund(tenantId, target.getId(), refund.refundId(), refund.amount()));
        items.flush();
        follow(userId, card, totals(List.of(target)));
    }

    private boolean hasPayment(Invoice invoice) {
        InvoiceEntries.InvoicePayment payment = entries.paymentsOf(List.of(invoice.getId())).get(invoice.getId());
        return payment != null && payment.paid().signum() > 0;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, PurchaseInfo> purchasesOf(Collection<UUID> transactionIds) {
        if (transactionIds.isEmpty()) {
            return Map.of();
        }
        List<InvoiceItem> found = items.findByTransactionIdIn(transactionIds).stream()
                .filter(item -> item.getKind() == InvoiceItemKind.PURCHASE || item.getKind() == InvoiceItemKind.CHARGE)
                .toList();
        if (found.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Invoice> byId = invoices.findAllById(found.stream().map(InvoiceItem::getInvoiceId).distinct()
                .toList()).stream().collect(Collectors.toMap(Invoice::getId, Function.identity()));
        Map<UUID, List<Invoice>> byTransaction = found.stream().collect(Collectors.groupingBy(
                InvoiceItem::getTransactionId, Collectors.mapping(item -> byId.get(item.getInvoiceId()),
                        Collectors.toList())));
        Map<UUID, PurchaseInfo> result = new HashMap<>();
        byTransaction.forEach((transactionId, list) -> result.put(transactionId, new PurchaseInfo(
                list.getFirst().getCreditCardId(), list.size(),
                list.stream().map(Invoice::getMonth).sorted().toList())));
        return result;
    }

    /**
     * As faturas dos meses, na ordem dos meses: as que existem são travadas (em ordem de id); as que faltam são
     * criadas com os dias atuais do cartão (decisão 80).
     */
    private List<Invoice> invoicesFor(UUID tenantId, CreditCard card, List<YearMonth> months) {
        List<Invoice> existing = invoices.findByCreditCardIdAndReferenceMonthIn(card.getId(),
                months.stream().map(month -> month.atDay(1)).toList());
        Map<YearMonth, Invoice> byMonth = new HashMap<>();
        if (!existing.isEmpty()) {
            invoices.findAllByIdInForUpdate(existing.stream().map(Invoice::getId).toList())
                    .forEach(invoice -> byMonth.put(invoice.getMonth(), invoice));
        }
        List<Invoice> result = new ArrayList<>();
        for (YearMonth month : months) {
            Invoice invoice = byMonth.get(month);
            if (invoice == null) {
                invoice = invoices.saveAndFlush(Invoice.create(tenantId, card.getId(), month,
                        InvoiceBook.closingOf(card, month), InvoiceBook.dueOf(card, month)));
            }
            result.add(invoice);
        }
        return result;
    }

    /** Nenhum item cai numa fatura já paga (RN-97); estornos ficam para depois do MVP. */
    private void refusePaid(List<Invoice> monthInvoices) {
        Map<UUID, InvoiceEntries.InvoicePayment> payments =
                entries.paymentsOf(monthInvoices.stream().map(Invoice::getId).toList());
        monthInvoices.stream()
                .filter(invoice -> payments.containsKey(invoice.getId()) && payments.get(invoice.getId()).settled())
                .findFirst()
                .ifPresent(invoice -> {
                    throw CardException.paidInvoice(InvoiceMonths.label(invoice.getMonth()));
                });
    }

    /**
     * O total de cada fatura: a soma dos itens cujas compras não foram canceladas (RN-94, RN-98). Roda depois do
     * flush, para ver o que a transação acabou de gravar.
     */
    Map<Invoice, BigDecimal> totals(Collection<Invoice> list) {
        List<InvoiceItem> found = items.findByInvoiceIdIn(list.stream().map(Invoice::getId).toList());
        Set<UUID> posted = transactions.postedAmong(found.stream().map(InvoiceItem::getTransactionId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<UUID, BigDecimal> sums = new HashMap<>();
        // O saldo levado (sem movimentação) conta sempre; os outros, enquanto a movimentação não for cancelada.
        found.stream().filter(item -> item.getTransactionId() == null || posted.contains(item.getTransactionId()))
                .forEach(item -> sums.merge(item.getInvoiceId(), item.getAmount(), BigDecimal::add));
        Map<Invoice, BigDecimal> totals = new LinkedHashMap<>();
        list.stream().sorted(Comparator.comparing(Invoice::getReferenceMonth))
                .forEach(invoice -> totals.put(invoice, sums.getOrDefault(invoice.getId(), ZERO)));
        return totals;
    }

    /** Grava os totais e faz o lançamento de cada fatura acompanhar o dela (RN-94). */
    private void follow(UUID userId, CreditCard card, Map<Invoice, BigDecimal> totals) {
        String name = accounts.getAccount(card.getAccountId()).name();
        totals.forEach((invoice, total) -> {
            invoice.setTotal(total);
            entries.follow(userId, invoice.getId(), InvoiceBook.entryDescription(name, invoice.getMonth()),
                    invoice.getDueDate(), total);
        });
    }
}
