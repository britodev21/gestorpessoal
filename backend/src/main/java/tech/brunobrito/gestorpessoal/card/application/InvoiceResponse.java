package tech.brunobrito.gestorpessoal.card.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceItemKind;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceStatus;

/**
 * Fatura como a API devolve (docs/architecture.md §10.6). {@code month} é "aaaa-mm"; {@code entryId} é o lançamento
 * a pagar dela, nulo para a fatura atual que ainda não existe. {@code credit} é o crédito da fatura quando os
 * estornos passam das compras (RN-112). {@code items} só vem na fatura de um mês.
 */
public record InvoiceResponse(String month, LocalDate closingDate, LocalDate dueDate, String totalAmount,
                              String paidAmount, String remainingAmount, String credit, InvoiceStatus status,
                              UUID entryId, List<Item> items, List<CategoryTotal> byCategory) {

    /**
     * Um item: compra à vista ou parcela, estorno, encargo ou saldo levado (§10.12), com os dados atuais da
     * movimentação. O saldo levado não tem movimentação nem categoria.
     */
    public record Item(UUID transactionId, InvoiceItemKind kind, LocalDate date, String description, UUID categoryId,
                       Integer installmentNumber, Integer installmentCount, String amount, boolean canceled) {
    }

    /** Quanto cada categoria soma na fatura, com os estornos descontados (§10.12). */
    public record CategoryTotal(UUID categoryId, String amount) {
    }

    InvoiceResponse withItems(List<Item> items, List<CategoryTotal> byCategory) {
        return new InvoiceResponse(month, closingDate, dueDate, totalAmount, paidAmount, remainingAmount, credit,
                status, entryId, items, byCategory);
    }
}
