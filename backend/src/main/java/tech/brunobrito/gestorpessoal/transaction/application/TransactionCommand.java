package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.transaction.domain.PaymentMethod;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Dados de criação e edição de uma movimentação. {@code date} nulo significa hoje no fuso do tenant.
 * {@code installmentCount} só vale na compra no cartão (RN-95); nulo é à vista.
 */
public record TransactionCommand(TransactionType type, UUID accountId, UUID destinationAccountId, UUID categoryId,
                                 BigDecimal amount, LocalDate date, String description, PaymentMethod paymentMethod,
                                 String notes, Integer installmentCount) {
}
