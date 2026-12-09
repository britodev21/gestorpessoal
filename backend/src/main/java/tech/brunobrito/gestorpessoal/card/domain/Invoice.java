package tech.brunobrito.gestorpessoal.card.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Fatura de um mês do cartão (RN-92, RN-94, docs/database.md §3.8). Tabela com RLS. Criada quando chega o
 * primeiro item; as datas ficam como foram calculadas na criação (decisão 80). O total é a soma dos itens de
 * compras não canceladas, mantida pela aplicação.
 */
@Entity
@Table(name = "invoices")
public class Invoice {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "credit_card_id", nullable = false, updatable = false)
    private UUID creditCardId;

    @Column(name = "reference_month", nullable = false, updatable = false)
    private LocalDate referenceMonth;

    @Column(name = "closing_date", nullable = false, updatable = false)
    private LocalDate closingDate;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Invoice() {
    }

    public static Invoice create(UUID tenantId, UUID creditCardId, YearMonth month, LocalDate closingDate,
                                 LocalDate dueDate) {
        Invoice invoice = new Invoice();
        invoice.tenantId = tenantId;
        invoice.creditCardId = creditCardId;
        invoice.referenceMonth = month.atDay(1);
        invoice.closingDate = closingDate;
        invoice.dueDate = dueDate;
        invoice.totalAmount = BigDecimal.ZERO.setScale(2);
        return invoice;
    }

    public void setTotal(BigDecimal total) {
        this.totalAmount = total;
    }

    public YearMonth getMonth() {
        return YearMonth.from(referenceMonth);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getCreditCardId() { return creditCardId; }
    public LocalDate getReferenceMonth() { return referenceMonth; }
    public LocalDate getClosingDate() { return closingDate; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
