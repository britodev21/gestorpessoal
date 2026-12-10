package tech.brunobrito.gestorpessoal.importing.infrastructure;

import java.util.UUID;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;

/** Quantas linhas de um lote estão em cada situação. */
public record StatusCount(UUID batchId, ImportRow.Status status, long count) {
}
