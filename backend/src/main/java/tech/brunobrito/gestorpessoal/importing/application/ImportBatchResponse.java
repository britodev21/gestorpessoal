package tech.brunobrito.gestorpessoal.importing.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnMapping;

/**
 * Um lote de importação. Na lista, {@code sample} e {@code rows} vêm vazias. Antes do mapeamento, {@code mapping} é a
 * sugestão e {@code sample} traz as primeiras linhas do arquivo como lidas; depois, {@code rows} traz as linhas
 * interpretadas (sem o cabeçalho).
 */
public record ImportBatchResponse(UUID id, UUID accountId, String accountName, String fileName, String fileType,
                                  String status, Instant createdAt, Instant confirmedAt, int totalRows, int validRows,
                                  int invalidRows, int duplicateRows, int ignoredRows, int importedRows,
                                  int columnCount, ColumnMapping mapping, List<List<String>> sample,
                                  List<ImportRowResponse> rows) {
}
