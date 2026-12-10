package tech.brunobrito.gestorpessoal.transaction.application;

import java.time.LocalDate;
import java.util.UUID;

/**
 * O mínimo de uma movimentação que outro módulo mostra: data, conta, se foi cancelada, e a descrição e a categoria
 * atuais (o item da fatura mostra a compra como ela está agora).
 */
public record TransactionSummary(UUID id, LocalDate date, UUID accountId, boolean canceled, String description,
                                 UUID categoryId) {
}
