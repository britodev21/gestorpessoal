package tech.brunobrito.gestorpessoal.schedule.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/**
 * Parcela do cronograma original, que nunca muda (RN-30, docs/database.md §3.5). O valor e o vencimento
 * vigentes ficam no lançamento previsto da parcela. A aplicação só lê e insere.
 */
@Entity
@Immutable
@Table(name = "installments")
public class Installment {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "installment_plan_id", nullable = false)
    private UUID planId;

    @Column(nullable = false)
    private int number;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Installment() {
    }

    public static Installment create(UUID tenantId, UUID planId, int number, BigDecimal amount, LocalDate dueDate) {
        Installment installment = new Installment();
        installment.tenantId = tenantId;
        installment.planId = planId;
        installment.number = number;
        installment.amount = amount;
        installment.dueDate = dueDate;
        return installment;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getPlanId() { return planId; }
    public int getNumber() { return number; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDueDate() { return dueDate; }
    public Instant getCreatedAt() { return createdAt; }
}
