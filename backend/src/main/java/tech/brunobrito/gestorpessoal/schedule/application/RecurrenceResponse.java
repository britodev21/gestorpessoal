package tech.brunobrito.gestorpessoal.schedule.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceFrequency;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceRule;

/**
 * Regra de recorrência como a API devolve (docs/architecture.md §10.5). {@code nextOccurrence} é a próxima
 * data ainda não gerada (nula quando a regra terminou); {@code entries} só vem no GET de uma regra.
 */
public record RecurrenceResponse(UUID id, EntryDirection direction, String description, String amount,
                                 UUID categoryId, UUID accountId, RecurrenceFrequency frequency, int intervalCount,
                                 LocalDate startDate, LocalDate endDate, LocalDate nextOccurrence, boolean active,
                                 List<EntryResponse> entries) {

    static RecurrenceResponse from(RecurrenceRule rule, List<EntryResponse> entries) {
        return new RecurrenceResponse(rule.getId(), rule.getDirection(), rule.getDescription(),
                EntryResponse.money(rule.getAmount()), rule.getCategoryId(), rule.getAccountId(), rule.getFrequency(),
                rule.getIntervalCount(), rule.getStartDate(), rule.getEndDate(), rule.getNextOccurrence(),
                rule.isActive(), entries);
    }
}
