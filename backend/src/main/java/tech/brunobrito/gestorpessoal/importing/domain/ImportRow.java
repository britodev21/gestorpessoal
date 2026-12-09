package tech.brunobrito.gestorpessoal.importing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Uma linha do extrato (RN-52 a RN-57, docs/database.md §3.6). Tabela com RLS. Nasce {@code PENDING} com o texto das
 * células; o mapeamento interpreta data, descrição, valor e direção e a deixa {@code VALID}, {@code INVALID},
 * {@code DUPLICATE} ou {@code IGNORED}; a confirmação a deixa {@code IMPORTED}, com a movimentação criada.
 */
@Entity
@Table(name = "import_rows")
public class ImportRow {

    public enum Direction { IN, OUT }

    public enum Type { INCOME, EXPENSE, TRANSFER, SETTLEMENT }

    public enum Status { PENDING, VALID, INVALID, DUPLICATE, IGNORED, IMPORTED }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "import_batch_id", nullable = false, updatable = false)
    private UUID importBatchId;

    @Column(name = "row_number", nullable = false, updatable = false)
    private int rowNumber;

    /** JSON com o texto de cada célula. */
    @Column(name = "raw_data", nullable = false, updatable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String rawData;

    @Column(name = "transaction_date")
    private LocalDate transactionDate;

    @Column(length = 255)
    private String description;

    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Direction direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "row_type", length = 30)
    private Type rowType;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "counterpart_account_id")
    private UUID counterpartAccountId;

    @Column(name = "scheduled_entry_id")
    private UUID scheduledEntryId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 64)
    private String fingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;

    @Column(name = "possible_duplicate", nullable = false)
    private boolean possibleDuplicate;

    /** JSON com a lista de mensagens de validação. */
    @Column(columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String errors;

    @Column(name = "transaction_id")
    private UUID transactionId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ImportRow() {
    }

    public static ImportRow pending(UUID tenantId, UUID batchId, int rowNumber, String rawData) {
        ImportRow row = new ImportRow();
        row.tenantId = tenantId;
        row.importBatchId = batchId;
        row.rowNumber = rowNumber;
        row.rawData = rawData;
        row.status = Status.PENDING;
        return row;
    }

    /** Volta a ser só o texto lido, para refazer o mapeamento sem reenviar o arquivo (decisão 102). */
    public void reset() {
        this.transactionDate = null;
        this.description = null;
        this.amount = null;
        this.direction = null;
        this.rowType = null;
        this.categoryId = null;
        this.counterpartAccountId = null;
        this.scheduledEntryId = null;
        this.fingerprint = null;
        this.status = Status.PENDING;
        this.possibleDuplicate = false;
        this.errors = null;
    }

    /** O fingerprint já está numa movimentação: não pode ser importada (RN-54). */
    public void alreadyImported() {
        this.status = Status.DUPLICATE;
    }

    /** Coincide em data e valor com uma movimentação da conta: entra ignorada, com o aviso (RN-55, decisão 103). */
    public void possibleDuplicate() {
        this.possibleDuplicate = true;
        this.status = Status.IGNORED;
    }

    /** A linha não pôde ser interpretada: fica com as mensagens. */
    public void invalid(LocalDate date, String description, BigDecimal amount, Direction direction, String errors) {
        this.transactionDate = date;
        this.description = description;
        this.amount = amount;
        this.direction = direction;
        this.errors = errors;
        this.status = Status.INVALID;
    }

    /** Interpretada e válida, com o fingerprint; o tipo sugerido vem da direção (RN-52a). */
    public void interpreted(LocalDate date, String description, BigDecimal amount, Direction direction,
                            String fingerprint) {
        this.transactionDate = date;
        this.description = description;
        this.amount = amount;
        this.direction = direction;
        this.fingerprint = fingerprint;
        this.status = Status.VALID;
        this.rowType = direction == Direction.IN ? Type.INCOME : Type.EXPENSE;
    }

    /** O tipo e o que ele pede; o que não pertence ao tipo é limpo. */
    public void classify(Type type, UUID categoryId, UUID counterpartAccountId, UUID scheduledEntryId) {
        this.rowType = type;
        this.categoryId = type == Type.INCOME || type == Type.EXPENSE ? categoryId : null;
        this.counterpartAccountId = type == Type.TRANSFER ? counterpartAccountId : null;
        this.scheduledEntryId = type == Type.SETTLEMENT ? scheduledEntryId : null;
    }

    public void rename(String description) {
        this.description = description;
    }

    /** Ignorar ou voltar a importar; só entre {@code VALID} e {@code IGNORED}. */
    public void ignore(boolean ignored) {
        this.status = ignored ? Status.IGNORED : Status.VALID;
    }

    public void imported(UUID transactionId) {
        this.transactionId = transactionId;
        this.status = Status.IMPORTED;
    }

    public UUID getId() { return id; }
    public UUID getImportBatchId() { return importBatchId; }
    public int getRowNumber() { return rowNumber; }
    public String getRawData() { return rawData; }
    public LocalDate getTransactionDate() { return transactionDate; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public Direction getDirection() { return direction; }
    public Type getRowType() { return rowType; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getCounterpartAccountId() { return counterpartAccountId; }
    public UUID getScheduledEntryId() { return scheduledEntryId; }
    public String getFingerprint() { return fingerprint; }
    public Status getStatus() { return status; }
    public boolean isPossibleDuplicate() { return possibleDuplicate; }
    public String getErrors() { return errors; }
    public UUID getTransactionId() { return transactionId; }
}
