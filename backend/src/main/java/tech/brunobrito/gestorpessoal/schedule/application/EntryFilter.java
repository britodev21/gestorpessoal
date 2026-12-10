package tech.brunobrito.gestorpessoal.schedule.application;

import java.time.LocalDate;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;

/** Filtros da lista de lançamentos previstos; {@code from} e {@code to} valem para o vencimento. */
public record EntryFilter(EntryDirection direction, EntrySituation situation, LocalDate from, LocalDate to,
                          UUID categoryId, UUID accountId) {
}
