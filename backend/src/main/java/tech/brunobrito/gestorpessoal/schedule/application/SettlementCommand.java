package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Registrar quitação de um ou mais lançamentos previstos (RN-15). {@code date} nulo é hoje;
 * {@code paymentMethod} é o nome do meio de pagamento ou nulo. Juros e desconto nulos valem zero.
 */
public record SettlementCommand(UUID accountId, LocalDate date, String description, String paymentMethod,
                                String notes, List<Allocation> allocations) {

    public record Allocation(UUID scheduledEntryId, BigDecimal amount, BigDecimal interestAmount,
                             BigDecimal discountAmount) {
    }
}
