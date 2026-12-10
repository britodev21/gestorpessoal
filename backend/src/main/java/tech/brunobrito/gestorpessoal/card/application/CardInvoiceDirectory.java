package tech.brunobrito.gestorpessoal.card.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.card.domain.CreditCard;
import tech.brunobrito.gestorpessoal.card.domain.Invoice;
import tech.brunobrito.gestorpessoal.card.infrastructure.CreditCardRepository;
import tech.brunobrito.gestorpessoal.card.infrastructure.InvoiceRepository;
import tech.brunobrito.gestorpessoal.schedule.application.CardInvoices;

/** De que cartão é cada fatura, para o módulo de lançamentos previstos. Depende só dos repositórios do cartão. */
@Component
class CardInvoiceDirectory implements CardInvoices {

    private final InvoiceRepository invoices;
    private final CreditCardRepository cards;

    CardInvoiceDirectory(InvoiceRepository invoices, CreditCardRepository cards) {
        this.invoices = invoices;
        this.cards = cards;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, CardInvoice> cardsOf(Collection<UUID> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return Map.of();
        }
        List<Invoice> found = invoices.findAllById(invoiceIds);
        Map<UUID, CreditCard> byId = cards.findAllById(found.stream().map(Invoice::getCreditCardId).distinct().toList())
                .stream().collect(Collectors.toMap(CreditCard::getId, Function.identity()));
        Map<UUID, CardInvoice> result = new HashMap<>();
        for (Invoice invoice : found) {
            CreditCard card = byId.get(invoice.getCreditCardId());
            result.put(invoice.getId(), new CardInvoice(card.getId(), card.getAccountId()));
        }
        return result;
    }
}
