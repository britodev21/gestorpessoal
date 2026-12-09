package tech.brunobrito.gestorpessoal.card.application;

import java.math.BigDecimal;
import tech.brunobrito.gestorpessoal.card.domain.CardBrand;

/** Dados de criação ou edição de um cartão (RN-90). O nome é o da conta. */
public record CreditCardCommand(String name, CardBrand brand, BigDecimal creditLimit, int closingDay, int dueDay) {
}
