package tech.brunobrito.gestorpessoal.transaction.domain;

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
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Movimentação: dinheiro que entrou, saiu ou mudou de conta (docs/database.md §3.4). Tabela com RLS.
 * Nunca é apagada; o cancelamento guarda data, autor e motivo (RN-08).
 */
@Entity
@Table(name = "transactions")
public class FinancialTransaction {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 30)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TransactionStatus status;

    @Column(name = "financial_account_id", nullable = false)
    private UUID accountId;

    @Column(name = "destination_account_id")
    private UUID destinationAccountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false, length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 30)
    private PaymentMethod paymentMethod;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "canceled_by")
    private UUID canceledBy;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    /** Preenchido quando veio de um extrato (RN-54); valor, data, tipo e contas não mudam mais (RN-59). */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "import_fingerprint", length = 64)
    private String importFingerprint;

    /** No estorno, a compra que ele devolve (RN-110); nulo nos outros tipos. */
    @Column(name = "refunded_transaction_id", updatable = false)
    private UUID refundedTransactionId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected FinancialTransaction() {
    }

    public static FinancialTransaction create(UUID tenantId, UUID createdBy, TransactionType type, UUID accountId,
                                              UUID destinationAccountId, UUID categoryId, BigDecimal amount,
                                              LocalDate date, String description, PaymentMethod paymentMethod,
                                              String notes) {
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.tenantId = tenantId;
        transaction.createdBy = createdBy;
        transaction.status = TransactionStatus.POSTED;
        transaction.update(type, accountId, destinationAccountId, categoryId, amount, date, description,
                paymentMethod, notes);
        return transaction;
    }

    /** Estorno de uma compra no cartão: na conta do cartão, com a categoria da compra (RN-110). */
    public static FinancialTransaction refund(UUID tenantId, UUID createdBy, FinancialTransaction purchase,
                                              BigDecimal amount, LocalDate date, String description) {
        FinancialTransaction refund = create(tenantId, createdBy, TransactionType.REFUND, purchase.getAccountId(),
                null, purchase.getCategoryId(), amount, date, description, PaymentMethod.CREDIT_CARD, null);
        refund.refundedTransactionId = purchase.getId();
        return refund;
    }

    /** No estorno, só a descrição e as observações mudam (RN-113). */
    public void describe(String description, String notes) {
        this.description = description;
        this.notes = notes;
    }

    /** Substitui os dados da movimentação (RN-09, movimentação comum: tudo pode mudar). */
    public void update(TransactionType type, UUID accountId, UUID destinationAccountId, UUID categoryId,
                       BigDecimal amount, LocalDate date, String description, PaymentMethod paymentMethod,
                       String notes) {
        this.type = type;
        this.accountId = accountId;
        this.destinationAccountId = destinationAccountId;
        this.categoryId = categoryId;
        this.amount = amount;
        this.date = date;
        this.description = description;
        this.paymentMethod = paymentMethod;
        this.notes = notes;
    }

    /** Cancela: sai do saldo e dos totais e não pode ser desfeito (RN-08). */
    /** Marca a movimentação como vinda de um extrato, logo depois de criada (RN-57). */
    public void markImported(String fingerprint) {
        this.importFingerprint = fingerprint;
    }

    public boolean isImported() {
        return importFingerprint != null;
    }

    public void cancel(Instant at, UUID by, String reason) {
        this.status = TransactionStatus.CANCELED;
        this.canceledAt = at;
        this.canceledBy = by;
        this.cancelReason = reason;
    }

    public boolean isCanceled() {
        return status == TransactionStatus.CANCELED;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public TransactionType getType() { return type; }
    public TransactionStatus getStatus() { return status; }
    public UUID getAccountId() { return accountId; }
    public UUID getDestinationAccountId() { return destinationAccountId; }
    public UUID getCategoryId() { return categoryId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDate() { return date; }
    public String getDescription() { return description; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public String getNotes() { return notes; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCanceledAt() { return canceledAt; }
    public UUID getCanceledBy() { return canceledBy; }
    public String getCancelReason() { return cancelReason; }
    public String getImportFingerprint() { return importFingerprint; }
    public UUID getRefundedTransactionId() { return refundedTransactionId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
