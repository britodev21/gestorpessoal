package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;

/** Dados de cadastro e edição de um lançamento previsto. Na edição, a direção precisa ser a mesma (RN-14). */
public record EntryCommand(EntryDirection direction, String description, BigDecimal amount, LocalDate dueDate,
                           LocalDate issueDate, UUID categoryId, UUID accountId, String notes) {
}
