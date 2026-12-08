package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Quanto uma quitação pagou ou recebeu de um lançamento previsto, com a descrição e a categoria dele (RN-15,
 * RN-17). Vem do módulo de lançamentos previstos pela interface {@link Settlements}.
 */
public record SettlementAllocation(UUID scheduledEntryId, String entryDescription, UUID entryCategoryId,
                                   BigDecimal amount, BigDecimal interestAmount, BigDecimal discountAmount) {
}
