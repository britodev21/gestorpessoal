package tech.brunobrito.gestorpessoal.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** Limite de gasto do mês do espaço: total (sem categoria) ou de uma categoria de despesa (RN-134). */
@Entity
@Table(name = "spending_limits")
public class SpendingLimit {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "category_id", updatable = false)
    private UUID categoryId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SpendingLimit() {
    }

    public static SpendingLimit create(UUID tenantId, UUID categoryId, BigDecimal amount) {
        SpendingLimit limit = new SpendingLimit();
        limit.tenantId = tenantId;
        limit.categoryId = categoryId;
        limit.amount = amount;
        return limit;
    }

    public void changeAmount(BigDecimal newAmount) {
        this.amount = newAmount;
    }

    public UUID getId() { return id; }
    public UUID getCategoryId() { return categoryId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
