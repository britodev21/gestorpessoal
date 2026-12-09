package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.card.domain.CardBrand;

/**
 * Cartão como a API devolve (docs/architecture.md §10.6). O nome e a situação são os da conta; {@code available}
 * = limite + saldo da conta (RN-91). {@code invoices} só vem no GET de um cartão, do mês mais novo ao mais antigo.
 */
public record CreditCardResponse(UUID id, UUID accountId, String name, CardBrand brand, String creditLimit,
                                 String available, int closingDay, int dueDay, boolean active,
                                 InvoiceResponse currentInvoice, List<InvoiceResponse> invoices) {

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
