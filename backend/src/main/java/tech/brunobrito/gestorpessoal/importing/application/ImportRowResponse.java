package tech.brunobrito.gestorpessoal.importing.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Uma linha do extrato na revisão: o texto lido, o que foi interpretado, o tipo escolhido e os avisos. */
public record ImportRowResponse(UUID id, int rowNumber, List<String> raw, LocalDate date, String description,
                                String amount, String direction, String rowType, UUID categoryId,
                                UUID counterpartAccountId, UUID scheduledEntryId, String status,
                                boolean possibleDuplicate, List<String> errors, UUID transactionId) {
}
