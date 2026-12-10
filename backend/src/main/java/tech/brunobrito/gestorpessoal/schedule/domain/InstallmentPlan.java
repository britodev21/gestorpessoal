package tech.brunobrito.gestorpessoal.schedule.domain;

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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * Parcelamento de boleto ou carnê (docs/database.md §3.5, RN-30 a RN-37) ou de uma compra no cartão (RN-95).
 * Tabela com RLS. Sempre a pagar; é cancelado, nunca excluído. O do cartão não tem lançamentos próprios: as
 * parcelas entram nas faturas.
 */
@Entity
@Table(name = "installment_plans")
public class InstallmentPlan {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 30, updatable = false)
    private PlanSource sourceType;

    @Column(name = "transaction_id", updatable = false)
    private UUID transactionId;

    /** O contrato de empréstimo do plano LOAN (RN-100). */
    @Column(name = "loan_contract_id", updatable = false)
    private UUID loanContractId;

    @Column(nullable = false, length = 255, updatable = false)
    private String description;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal totalAmount;

    @Column(name = "installment_count", nullable = false, updatable = false)
    private int installmentCount;

    @Column(name = "first_due_date", nullable = false, updatable = false)
    private LocalDate firstDueDate;

    @Column(name = "category_id", updatable = false)
    private UUID categoryId;

    @Column(name = "financial_account_id", updatable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PlanStatus status;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InstallmentPlan() {
    }

    public static InstallmentPlan create(UUID tenantId, UUID createdBy, String description, BigDecimal totalAmount,
                                         int installmentCount, LocalDate firstDueDate, UUID categoryId,
                                         UUID accountId) {
        InstallmentPlan plan = new InstallmentPlan();
        plan.tenantId = tenantId;
        plan.sourceType = PlanSource.MANUAL;
        plan.createdBy = createdBy;
        plan.description = description;
        plan.totalAmount = totalAmount;
        plan.installmentCount = installmentCount;
        plan.firstDueDate = firstDueDate;
        plan.categoryId = categoryId;
        plan.accountId = accountId;
        plan.status = PlanStatus.ACTIVE;
        return plan;
    }

    /** O plano de uma compra parcelada no cartão (RN-95): sem categoria nem conta, que são as da compra. */
    public static InstallmentPlan forCardPurchase(UUID tenantId, UUID createdBy, UUID transactionId,
                                                 String description, BigDecimal totalAmount, int installmentCount,
                                                 LocalDate firstDueDate) {
        InstallmentPlan plan = create(tenantId, createdBy, description, totalAmount, installmentCount, firstDueDate,
                null, null);
        plan.sourceType = PlanSource.CREDIT_CARD;
        plan.transactionId = transactionId;
        return plan;
    }

    /** O plano de um empréstimo (RN-100): categoria do contrato e lançamentos a pagar, sem conta. */
    public static InstallmentPlan forLoan(UUID tenantId, UUID createdBy, UUID loanContractId, String description,
                                          BigDecimal totalAmount, int installmentCount, LocalDate firstDueDate,
                                          UUID categoryId) {
        InstallmentPlan plan = create(tenantId, createdBy, description, totalAmount, installmentCount, firstDueDate,
                categoryId, null);
        plan.sourceType = PlanSource.LOAN;
        plan.loanContractId = loanContractId;
        return plan;
    }

    public UUID getLoanContractId() { return loanContractId; }

    /** Cancela com motivo (RN-35); os lançamentos são tratados por quem chama. */
    public void cancel(Instant at, String reason) {
        status = PlanStatus.CANCELED;
        canceledAt = at;
        cancelReason = reason;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public PlanSource getSourceType() { return sourceType; }
    public UUID getTransactionId() { return transactionId; }
    public String getDescription() { return description; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public int getInstallmentCount() { return installmentCount; }
    public LocalDate getFirstDueDate() { return firstDueDate; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getAccountId() { return accountId; }
    public PlanStatus getStatus() { return status; }
    public Instant getCanceledAt() { return canceledAt; }
    public String getCancelReason() { return cancelReason; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
