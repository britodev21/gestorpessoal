package tech.brunobrito.gestorpessoal.card.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    /** Nulo só no saldo levado (CARRYOVER), que não é movimentação. */
    @Column(name = "transaction_id")
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_kind", nullable = false)
    private InvoiceItemKind kind;

    /** No saldo levado, a outra fatura do par (RN-115). */
    @Column(name = "related_invoice_id")
    private UUID relatedInvoiceId;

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
        item.kind = InvoiceItemKind.PURCHASE;
        return item;
    }

    /** O estorno, negativo, na fatura (RN-112). */
    public static InvoiceItem refund(UUID tenantId, UUID invoiceId, UUID refundId, BigDecimal amount) {
        InvoiceItem item = create(tenantId, invoiceId, refundId, null, amount.negate());
        item.kind = InvoiceItemKind.REFUND;
        return item;
    }

    /** O encargo na fatura escolhida (RN-114). */
    public static InvoiceItem charge(UUID tenantId, UUID invoiceId, UUID chargeId, BigDecimal amount) {
        InvoiceItem item = create(tenantId, invoiceId, chargeId, null, amount);
        item.kind = InvoiceItemKind.CHARGE;
        return item;
    }

    /** Uma metade do saldo levado: {@code amount} nesta fatura, ligada à outra fatura do par (RN-115). */
    public static InvoiceItem carryover(UUID tenantId, UUID invoiceId, UUID relatedInvoiceId, BigDecimal amount) {
        InvoiceItem item = create(tenantId, invoiceId, null, null, amount);
        item.kind = InvoiceItemKind.CARRYOVER;
        item.relatedInvoiceId = relatedInvoiceId;
        return item;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getInvoiceId() { return invoiceId; }
    public UUID getTransactionId() { return transactionId; }
    public UUID getInstallmentId() { return installmentId; }
    public InvoiceItemKind getKind() { return kind; }
    public UUID getRelatedInvoiceId() { return relatedInvoiceId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
