package tech.brunobrito.gestorpessoal.card.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceStatus;

/**
 * Fatura como a API devolve (docs/architecture.md §10.6). {@code month} é "aaaa-mm"; {@code entryId} é o lançamento
 * a pagar dela, nulo para a fatura atual que ainda não existe. {@code credit} é o crédito da fatura quando os
 * estornos passam das compras (RN-112). {@code items} só vem na fatura de um mês.
 */
public record InvoiceResponse(String month, LocalDate closingDate, LocalDate dueDate, String totalAmount,
                              String paidAmount, String remainingAmount, String credit, InvoiceStatus status,
                              UUID entryId, List<Item> items) {

    /** Um item: a compra à vista ou uma parcela dela, com os dados atuais da compra. */
    public record Item(UUID transactionId, LocalDate date, String description, UUID categoryId,
                       Integer installmentNumber, Integer installmentCount, String amount, boolean canceled) {
    }

    InvoiceResponse withItems(List<Item> items) {
        return new InvoiceResponse(month, closingDate, dueDate, totalAmount, paidAmount, remainingAmount, credit,
                status, entryId, items);
    }
}
