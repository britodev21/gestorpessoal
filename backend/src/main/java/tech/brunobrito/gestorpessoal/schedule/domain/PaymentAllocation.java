package tech.brunobrito.gestorpessoal.schedule.domain;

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
 * Quanto de uma quitação (a movimentação) foi para um lançamento previsto (docs/database.md §3.4).
 * Imutável: quando a quitação é cancelada, a alocação fica e deixa de contar (RN-16).
 */
@Entity
@Immutable
@Table(name = "payment_allocations")
public class PaymentAllocation {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "transaction_id", nullable = false, updatable = false)
    private UUID transactionId;

    @Column(name = "scheduled_entry_id", nullable = false, updatable = false)
    private UUID scheduledEntryId;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(name = "interest_amount", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal interestAmount;

    @Column(name = "discount_amount", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal discountAmount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PaymentAllocation() {
    }

    public static PaymentAllocation create(UUID tenantId, UUID transactionId, UUID scheduledEntryId, BigDecimal amount,
                                           BigDecimal interestAmount, BigDecimal discountAmount) {
        PaymentAllocation allocation = new PaymentAllocation();
        allocation.tenantId = tenantId;
        allocation.transactionId = transactionId;
        allocation.scheduledEntryId = scheduledEntryId;
        allocation.amount = amount;
        allocation.interestAmount = interestAmount;
        allocation.discountAmount = discountAmount;
        return allocation;
    }

    /** O dinheiro que esta alocação moveu: principal + juros − desconto (RN-15, RN-17). */
    public BigDecimal cash() {
        return amount.add(interestAmount).subtract(discountAmount);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getTransactionId() { return transactionId; }
    public UUID getScheduledEntryId() { return scheduledEntryId; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getInterestAmount() { return interestAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public Instant getCreatedAt() { return createdAt; }
}
