package tech.brunobrito.gestorpessoal.importing.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountResponse;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnGuess;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnMapping;
import tech.brunobrito.gestorpessoal.importing.domain.CsvReader;
import tech.brunobrito.gestorpessoal.importing.domain.Fingerprints;
import tech.brunobrito.gestorpessoal.importing.domain.ImportBatch;
import tech.brunobrito.gestorpessoal.importing.domain.ImportFileException;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;
import tech.brunobrito.gestorpessoal.importing.domain.SheetData;
import tech.brunobrito.gestorpessoal.importing.domain.XlsxReader;
import tech.brunobrito.gestorpessoal.importing.infrastructure.ImportBatchRepository;
import tech.brunobrito.gestorpessoal.importing.infrastructure.ImportRowRepository;
import tech.brunobrito.gestorpessoal.importing.infrastructure.StatusCount;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/**
 * A importação de extrato (docs/architecture.md §10.9, RN-50 a RN-59): enviar o arquivo, escolher as colunas,
 * revisar as linhas, confirmar ou cancelar. Nada vai para as movimentações antes da confirmação (RN-50).
 */
@Service
public class ImportService {

    static final int MAX_BYTES = 5 * 1024 * 1024;
    static final int MAX_ROWS = 5000;
    private static final int SAMPLE = 6;

    /** O que fica em {@code column_mapping}: quantas colunas o arquivo tem e o mapeamento (sugerido ou usado). */
    record StoredMapping(int columnCount, ColumnMapping mapping) {
    }

    private final ImportBatchRepository batches;
    private final ImportRowRepository rows;
    private final AccountService accounts;
    private final TenantService tenants;
    private final RowInterpreter interpreter;
    private final ImportReview review;
    private final JsonMapper json;
    private final Clock clock;

    private final PlanService plans;

    public ImportService(ImportBatchRepository batches, ImportRowRepository rows, AccountService accounts,
                         TenantService tenants, RowInterpreter interpreter, ImportReview review, JsonMapper json,
                         Clock clock, PlanService plans) {
        this.plans = plans;
        this.batches = batches;
        this.rows = rows;
        this.accounts = accounts;
        this.tenants = tenants;
        this.interpreter = interpreter;
        this.review = review;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ImportBatchResponse> list() {
        Map<UUID, String> names = accountNames();
        Map<UUID, Map<ImportRow.Status, Long>> counts = new HashMap<>();
        for (StatusCount count : rows.countByBatchAndStatus()) {
            counts.computeIfAbsent(count.batchId(), id -> new EnumMap<>(ImportRow.Status.class))
                    .put(count.status(), count.count());
        }
        return batches.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(batch -> response(batch, names, counts.getOrDefault(batch.getId(), Map.of()), List.of(),
                        List.of()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ImportBatchResponse get(UUID id) {
        ImportBatch batch = batches.findById(id).orElseThrow(ImportException::notFound);
        return detail(batch, rows.findByImportBatchIdOrderByRowNumber(id));
    }

    /**
     * Lê o arquivo e cria o lote com as linhas como foram lidas e a sugestão de mapeamento (RN-51, RN-53, RN-58).
     * O arquivo em si não é guardado.
     */
    @Transactional
    public ImportBatchResponse upload(UUID userId, String fileName, byte[] bytes, String accountIdText) {
        plans.requirePro(ProFeature.IMPORT);
        UUID tenantId = TenantContextHolder.require();
        Map<String, String> errors = new LinkedHashMap<>();
        AccountSummary account = statementAccount(accountIdText, errors);
        ImportBatch.FileType type = typeOf(fileName, bytes, errors);
        if (!errors.isEmpty()) {
            throw ImportException.invalid(errors);
        }
        if (bytes.length > MAX_BYTES) {
            throw ImportException.tooLarge();
        }
        SheetData sheet = read(type, bytes);
        if (sheet.rows().isEmpty()) {
            throw ImportException.invalid(Map.of("file", "O arquivo não tem linhas."));
        }
        if (sheet.rows().size() > MAX_ROWS + 1) {
            throw ImportException.invalid(Map.of("file", "O arquivo passa de 5.000 linhas."));
        }
        String sha = Fingerprints.sha256(bytes);
        if (batches.existsActive(account.id(), sha)) {
            throw ImportException.alreadySent();
        }
        int columns = sheet.rows().stream().mapToInt(List::size).max().orElse(0);
        ColumnMapping suggested = ColumnGuess.guess(sheet.rows());
        ImportBatch batch = ImportBatch.create(tenantId, userId, account.id(), cleanName(fileName), type, sha,
                json.writeValueAsString(new StoredMapping(columns, suggested)), sheet.rows().size());
        try {
            batches.saveAndFlush(batch);
        } catch (DataIntegrityViolationException sameFileMeanwhile) {
            throw ImportException.alreadySent();
        }
        List<ImportRow> lines = new ArrayList<>();
        for (int i = 0; i < sheet.rows().size(); i++) {
            lines.add(ImportRow.pending(tenantId, batch.getId(), i + 1, json.writeValueAsString(sheet.rows().get(i))));
        }
        rows.saveAll(lines);
        return detail(batch, lines);
    }

    /**
     * Interpreta as linhas com as colunas escolhidas e deixa o lote pronto para a revisão. Pode ser refeito enquanto
     * o lote está em revisão: as linhas voltam ao texto lido e são interpretadas de novo (decisão 102).
     */
    @Transactional
    public ImportBatchResponse map(UUID id, ImportMappingCommand command) {
        ImportBatch batch = batches.findByIdForUpdate(id).orElseThrow(ImportException::notFound);
        if (!batch.isOpen()) {
            throw ImportException.closed();
        }
        StoredMapping stored = storedMapping(batch);
        ColumnMapping mapping = validated(command, stored.columnCount());
        List<ImportRow> all = rows.findByImportBatchIdOrderByRowNumber(id);
        all.forEach(ImportRow::reset);
        List<ImportRow> data = mapping.hasHeader() && !all.isEmpty() ? all.subList(1, all.size()) : all;
        interpreter.interpret(batch.getFinancialAccountId(), data, mapping, tenants.today(batch.getTenantId()));
        Map<ImportRow.Status, Long> counts = countsOf(all);
        batch.ready(json.writeValueAsString(new StoredMapping(stored.columnCount(), mapping)), data.size(),
                count(counts, ImportRow.Status.VALID), count(counts, ImportRow.Status.INVALID),
                count(counts, ImportRow.Status.DUPLICATE));
        rows.saveAll(all);
        return detail(batch, all);
    }

    /** Ajusta uma linha na revisão (RN-56): tipo e escolhas, descrição e ignorar. */
    @Transactional
    public ImportBatchResponse updateRow(UUID batchId, UUID rowId, ImportRowCommand command) {
        ImportBatch batch = reviewable(batchId);
        List<ImportRow> all = rows.findByImportBatchIdOrderByRowNumber(batchId);
        ImportRow row = all.stream().filter(candidate -> candidate.getId().equals(rowId)).findFirst()
                .orElseThrow(ImportException::rowNotFound);
        if (row.getStatus() != ImportRow.Status.VALID && row.getStatus() != ImportRow.Status.IGNORED) {
            throw ImportException.rowLocked();
        }
        review.update(batch.getFinancialAccountId(), row, all, command);
        rows.saveAll(all);
        return detail(batch, all);
    }

    /**
     * Cria, numa transação só, o que cada linha válida pede e marca o lote como confirmado (RN-57). Se alguma linha
     * estiver incompleta ou não servir mais, nada é gravado e a resposta lista as linhas ({@code rows[n]}).
     */
    @Transactional
    public ImportBatchResponse confirm(UUID userId, UUID id) {
        ImportBatch batch = reviewable(id);
        List<ImportRow> all = rows.findByImportBatchIdOrderByRowNumber(id);
        List<ImportRow> chosen = all.stream().filter(row -> row.getStatus() == ImportRow.Status.VALID).toList();
        if (chosen.isEmpty()) {
            throw ImportException.invalid(Map.of("rows", "Nenhuma linha para importar."));
        }
        Optional<AccountSummary> statement = accounts.lockForMovement(batch.getFinancialAccountId());
        if (statement.isEmpty() || !statement.get().active()) {
            throw ImportException.invalid(Map.of("accountId", "A conta do extrato foi arquivada."));
        }
        Map<UUID, BigDecimal> principals = new HashMap<>();
        Map<String, String> errors = review.problems(batch.getFinancialAccountId(), chosen, principals);
        if (!errors.isEmpty()) {
            throw ImportException.invalid(errors);
        }
        for (ImportRow row : chosen) {
            row.imported(review.create(userId, batch.getFinancialAccountId(), row, principals.get(row.getId())));
        }
        batch.confirm(clock.instant());
        rows.saveAll(all);
        return detail(batch, all);
    }

    /** O lote em revisão, travado; sem mapeamento ainda, ou já encerrado, não há revisão. */
    private ImportBatch reviewable(UUID id) {
        ImportBatch batch = batches.findByIdForUpdate(id).orElseThrow(ImportException::notFound);
        if (batch.getStatus() == ImportBatch.Status.PROCESSING) {
            throw ImportException.notMapped();
        }
        if (batch.getStatus() != ImportBatch.Status.READY) {
            throw ImportException.closed();
        }
        return batch;
    }

    /** Cancela um lote ainda não confirmado; o mesmo arquivo pode ser enviado de novo (RN-53, RN-56). */
    @Transactional
    public ImportBatchResponse cancel(UUID id) {
        ImportBatch batch = batches.findByIdForUpdate(id).orElseThrow(ImportException::notFound);
        if (!batch.isOpen()) {
            throw ImportException.closed();
        }
        batch.cancel();
        return detail(batch, rows.findByImportBatchIdOrderByRowNumber(id));
    }

    // ----- leitura do arquivo -----

    /** A conta do extrato: existe, não é cartão e está ativa (RN-51). Fica travada em modo compartilhado. */
    private AccountSummary statementAccount(String accountIdText, Map<String, String> errors) {
        Optional<UUID> id = parseUuid(accountIdText);
        if (id.isEmpty()) {
            errors.put("accountId", "Escolha a conta do extrato.");
            return null;
        }
        Optional<AccountSummary> account = accounts.lockForMovement(id.get());
        if (account.isEmpty()) {
            errors.put("accountId", "Conta não encontrada.");
        } else if (account.get().creditCard()) {
            errors.put("accountId", "Escolha uma conta que não seja cartão.");
        } else if (!account.get().active()) {
            errors.put("accountId", "A conta está arquivada.");
        }
        return account.orElse(null);
    }

    private static Optional<UUID> parseUuid(String text) {
        try {
            return text == null || text.isBlank() ? Optional.empty() : Optional.of(UUID.fromString(text.strip()));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    private static ImportBatch.FileType typeOf(String fileName, byte[] bytes, Map<String, String> errors) {
        if (bytes == null) {
            errors.put("file", "Escolha o arquivo do extrato.");
            return null;
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT).strip();
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        return switch (extension) {
            case "csv", "txt" -> ImportBatch.FileType.CSV;
            case "xlsx" -> ImportBatch.FileType.XLSX;
            case "xls" -> {
                errors.put("file", "Planilhas .xls antigas não são aceitas. Salve como XLSX ou exporte em CSV.");
                yield null;
            }
            default -> {
                errors.put("file", "Envie o extrato em CSV ou XLSX.");
                yield null;
            }
        };
    }

    private static SheetData read(ImportBatch.FileType type, byte[] bytes) {
        try {
            return type == ImportBatch.FileType.CSV ? CsvReader.read(bytes) : XlsxReader.read(bytes, MAX_ROWS + 1);
        } catch (ImportFileException unreadable) {
            throw ImportException.invalid(Map.of("file", unreadable.getMessage()));
        }
    }

    private static String cleanName(String fileName) {
        String name = fileName == null || fileName.isBlank() ? "extrato" : fileName.strip();
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    // ----- mapeamento -----

    private static ColumnMapping validated(ImportMappingCommand command, int columnCount) {
        Map<String, String> errors = new LinkedHashMap<>();
        boolean split = command.amountColumn() == null
                && (command.debitColumn() != null || command.creditColumn() != null);
        if (command.dateColumn() == null) {
            errors.put("dateColumn", "Escolha a coluna da data.");
        }
        if (command.descriptionColumn() == null) {
            errors.put("descriptionColumn", "Escolha a coluna da descrição.");
        }
        if (command.amountColumn() == null && !split) {
            errors.put("amountColumn", "Escolha a coluna do valor ou as de débito e crédito.");
        }
        Map<String, Integer> chosen = new LinkedHashMap<>();
        chosen.put("dateColumn", command.dateColumn());
        chosen.put("descriptionColumn", command.descriptionColumn());
        chosen.put("amountColumn", command.amountColumn());
        if (split) {
            chosen.put("debitColumn", command.debitColumn());
            chosen.put("creditColumn", command.creditColumn());
        }
        List<Integer> seen = new ArrayList<>();
        chosen.forEach((field, column) -> {
            if (column == null) {
                return;
            }
            if (column < 0 || column >= columnCount) {
                errors.putIfAbsent(field, "Essa coluna não existe no arquivo.");
            } else if (seen.contains(column)) {
                errors.putIfAbsent(field, "Use colunas diferentes para data, descrição e valor.");
            }
            seen.add(column);
        });
        if (!errors.isEmpty()) {
            throw ImportException.invalid(errors);
        }
        return new ColumnMapping(command.hasHeader() == null || command.hasHeader(), command.dateColumn(),
                command.descriptionColumn(), split ? null : command.amountColumn(),
                split ? command.debitColumn() : null, split ? command.creditColumn() : null,
                !split && Boolean.TRUE.equals(command.positiveIsOut()));
    }

    StoredMapping storedMapping(ImportBatch batch) {
        return json.readValue(batch.getColumnMapping(), StoredMapping.class);
    }

    // ----- respostas -----

    private Map<UUID, String> accountNames() {
        return accounts.listAccounts().stream().collect(Collectors.toMap(AccountResponse::id, AccountResponse::name));
    }

    ImportBatchResponse detail(ImportBatch batch, List<ImportRow> all) {
        List<List<String>> sample = all.stream().limit(SAMPLE).map(interpreter::cellsOf).toList();
        List<ImportRowResponse> shown = all.stream()
                .filter(row -> row.getStatus() != ImportRow.Status.PENDING)
                .map(this::rowResponse)
                .toList();
        return response(batch, accountNames(), countsOf(all), sample, shown);
    }

    private ImportBatchResponse response(ImportBatch batch, Map<UUID, String> names, Map<ImportRow.Status, Long> counts,
                                         List<List<String>> sample, List<ImportRowResponse> shown) {
        StoredMapping stored = storedMapping(batch);
        int total = batch.getStatus() == ImportBatch.Status.PROCESSING ? batch.getTotalRows()
                : (int) counts.entrySet().stream().filter(e -> e.getKey() != ImportRow.Status.PENDING)
                        .mapToLong(Map.Entry::getValue).sum();
        return new ImportBatchResponse(batch.getId(), batch.getFinancialAccountId(),
                names.get(batch.getFinancialAccountId()), batch.getFileName(), batch.getFileType().name(),
                batch.getStatus().name(), batch.getCreatedAt(), batch.getConfirmedAt(), total,
                count(counts, ImportRow.Status.VALID), count(counts, ImportRow.Status.INVALID),
                count(counts, ImportRow.Status.DUPLICATE), count(counts, ImportRow.Status.IGNORED),
                count(counts, ImportRow.Status.IMPORTED), stored.columnCount(), stored.mapping(), sample, shown);
    }

    private ImportRowResponse rowResponse(ImportRow row) {
        List<String> errors = row.getErrors() == null ? List.of()
                : json.readValue(row.getErrors(), new TypeReference<List<String>>() { });
        return new ImportRowResponse(row.getId(), row.getRowNumber(), interpreter.cellsOf(row), row.getTransactionDate(),
                row.getDescription(),
                row.getAmount() == null ? null : row.getAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString(),
                row.getDirection() == null ? null : row.getDirection().name(),
                row.getRowType() == null ? null : row.getRowType().name(), row.getCategoryId(),
                row.getCounterpartAccountId(), row.getScheduledEntryId(), row.getStatus().name(),
                row.isPossibleDuplicate(), errors, row.getTransactionId());
    }

    private static Map<ImportRow.Status, Long> countsOf(List<ImportRow> all) {
        Map<ImportRow.Status, Long> counts = new EnumMap<>(ImportRow.Status.class);
        all.forEach(row -> counts.merge(row.getStatus(), 1L, Long::sum));
        return counts;
    }

    private static int count(Map<ImportRow.Status, Long> counts, ImportRow.Status status) {
        return counts.getOrDefault(status, 0L).intValue();
    }
}
