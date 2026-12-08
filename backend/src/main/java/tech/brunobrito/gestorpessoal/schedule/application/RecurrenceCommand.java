package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceFrequency;

/** Dados de criação e alteração de uma regra. Na alteração, a agenda precisa ser a mesma (RN-25). */
public record RecurrenceCommand(EntryDirection direction, String description, BigDecimal amount, UUID categoryId,
                                UUID accountId, RecurrenceFrequency frequency, int intervalCount,
                                LocalDate startDate, LocalDate endDate) {
}
