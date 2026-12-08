package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A movimentação de uma quitação, pedida pelo módulo de lançamentos previstos (RN-15): recebimento vira
 * receita, pagamento vira despesa, sem categoria. {@code paymentMethod} é o nome do meio de pagamento ou nulo;
 * {@code date} nulo é hoje. {@code allocations} vai para a auditoria da criação (RN-70).
 */
public record SettlementTransaction(boolean receipt, UUID accountId, BigDecimal amount, LocalDate date,
                                    String description, String paymentMethod, String notes,
                                    List<Map<String, Object>> allocations) {
}
