package tech.brunobrito.gestorpessoal.card.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/**
 * Item da fatura: a compra à vista ou uma parcela dela (RN-93, RN-95, docs/database.md §3.8). Nunca muda nem
 * é apagado; quando a compra é cancelada, deixa de contar no total (RN-98). A aplicação só lê e insere.
 */
@Entity
@Immutable
@Table(name = "invoice_items")
public class InvoiceItem {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "installment_id")
    private UUID installmentId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InvoiceItem() {
    }

    public static InvoiceItem create(UUID tenantId, UUID invoiceId, UUID transactionId, UUID installmentId,
                                     BigDecimal amount) {
        InvoiceItem item = new InvoiceItem();
        item.tenantId = tenantId;
        item.invoiceId = invoiceId;
        item.transactionId = transactionId;
        item.installmentId = installmentId;
        item.amount = amount;
        return item;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getInvoiceId() { return invoiceId; }
    public UUID getTransactionId() { return transactionId; }
    public UUID getInstallmentId() { return installmentId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
