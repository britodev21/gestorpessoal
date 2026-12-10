package tech.brunobrito.gestorpessoal.schedule.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Parcelamento como a API devolve (docs/architecture.md §10.5). {@code status}: {@code ACTIVE},
 * {@code FINISHED} (nenhuma parcela em aberto, calculado) ou {@code CANCELED}. {@code installments} só vem no
 * GET de um parcelamento: cada parcela com o valor e o vencimento contratados e o lançamento com os vigentes.
 */
public record InstallmentPlanResponse(UUID id, String description, String totalAmount, int installmentCount,
                                      LocalDate firstDueDate, UUID categoryId, UUID accountId, String status,
                                      int paidCount, LocalDate nextDueDate, String cancelReason,
                                      List<InstallmentView> installments) {

    /** Uma parcela do cronograma original e o lançamento dela. */
    public record InstallmentView(int number, String amount, LocalDate dueDate, EntryRef entry) {
    }

    /** O lançamento da parcela: valor e vencimento vigentes e a situação efetiva (com atrasado). */
    public record EntryRef(UUID id, String amount, LocalDate dueDate, String status) {
    }
}
