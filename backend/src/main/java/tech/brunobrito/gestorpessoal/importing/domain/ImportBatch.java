package tech.brunobrito.gestorpessoal.importing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Um extrato enviado para uma conta (RN-50 a RN-53, docs/database.md §3.6). Tabela com RLS. O arquivo não é
 * guardado (RN-58): ficam os cabeçalhos e o mapeamento em {@code column_mapping} e as linhas em {@code import_rows}.
 */
@Entity
@Table(name = "import_batches")
public class ImportBatch {

    public enum FileType { CSV, XLSX }

    public enum Status { PROCESSING, READY, CONFIRMED, CANCELED, FAILED }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "financial_account_id", nullable = false, updatable = false)
    private UUID financialAccountId;

    @Column(name = "file_name", nullable = false, updatable = false, length = 255)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_type", nullable = false, updatable = false, length = 30)
    private FileType fileType;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "file_sha256", nullable = false, updatable = false, length = 64)
    private String fileSha256;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;

    /** JSON com os cabeçalhos lidos e o mapeamento usado. */
    @Column(name = "column_mapping", columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String columnMapping;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "valid_rows", nullable = false)
    private int validRows;

    @Column(name = "invalid_rows", nullable = false)
    private int invalidRows;

    @Column(name = "duplicate_rows", nullable = false)
    private int duplicateRows;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ImportBatch() {
    }

    public static ImportBatch create(UUID tenantId, UUID userId, UUID accountId, String fileName, FileType fileType,
                                     String sha256, String columnMapping, int totalRows) {
        ImportBatch batch = new ImportBatch();
        batch.tenantId = tenantId;
        batch.createdBy = userId;
        batch.financialAccountId = accountId;
        batch.fileName = fileName;
        batch.fileType = fileType;
        batch.fileSha256 = sha256;
        batch.status = Status.PROCESSING;
        batch.columnMapping = columnMapping;
        batch.totalRows = totalRows;
        return batch;
    }

    /** As linhas foram interpretadas com o mapeamento: o lote vai para a revisão. */
    public void ready(String columnMapping, int total, int valid, int invalid, int duplicate) {
        this.status = Status.READY;
        this.columnMapping = columnMapping;
        this.totalRows = total;
        this.validRows = valid;
        this.invalidRows = invalid;
        this.duplicateRows = duplicate;
    }

    public void confirm(Instant when) {
        this.status = Status.CONFIRMED;
        this.confirmedAt = when;
    }

    public void cancel() {
        this.status = Status.CANCELED;
    }

    public boolean isOpen() {
        return status == Status.PROCESSING || status == Status.READY;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getFinancialAccountId() { return financialAccountId; }
    public String getFileName() { return fileName; }
    public FileType getFileType() { return fileType; }
    public String getFileSha256() { return fileSha256; }
    public Status getStatus() { return status; }
    public String getColumnMapping() { return columnMapping; }
    public int getTotalRows() { return totalRows; }
    public int getValidRows() { return validRows; }
    public int getInvalidRows() { return invalidRows; }
    public int getDuplicateRows() { return duplicateRows; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
