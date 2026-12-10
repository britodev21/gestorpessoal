package tech.brunobrito.gestorpessoal.loan.domain;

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
 * Contrato de empréstimo ou financiamento (docs/architecture.md §10.13, RN-100 a RN-106). O cronograma fica no plano
 * de parcelamento LOAN; quitado é calculado pelas parcelas (RN-105), e só o cancelamento é gravado.
 */
@Entity
@Table(name = "loan_contracts")
public class LoanContract {

    public enum Status { ACTIVE, CANCELED }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 100)
    private String lender;

    @Column(name = "principal_amount", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal principalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "amortization_system", nullable = false, length = 20, updatable = false)
    private AmortizationSystem system;

    @Column(name = "interest_rate", precision = 10, scale = 6, updatable = false)
    private BigDecimal interestRate;

    @Column(name = "installment_amount", precision = 15, scale = 2, updatable = false)
    private BigDecimal installmentAmount;

    @Column(name = "total_installments", nullable = false, updatable = false)
    private int totalInstallments;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "first_due_date", nullable = false, updatable = false)
    private LocalDate firstDueDate;

    @Column(name = "category_id", nullable = false, updatable = false)
    private UUID categoryId;

    @Column(name = "financial_account_id", updatable = false)
    private UUID accountId;

    @Column(name = "disbursement_transaction_id")
    private UUID disbursementTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LoanContract() {
    }

    public static LoanContract create(UUID tenantId, UUID createdBy, String name, String lender,
                                      BigDecimal principalAmount, AmortizationSystem system, BigDecimal interestRate,
                                      BigDecimal installmentAmount, int totalInstallments, LocalDate startDate,
                                      LocalDate firstDueDate, UUID categoryId, UUID accountId, String notes) {
        LoanContract contract = new LoanContract();
        contract.tenantId = tenantId;
        contract.createdBy = createdBy;
        contract.name = name;
        contract.lender = lender;
        contract.principalAmount = principalAmount;
        contract.system = system;
        contract.interestRate = interestRate;
        contract.installmentAmount = installmentAmount;
        contract.totalInstallments = totalInstallments;
        contract.startDate = startDate;
        contract.firstDueDate = firstDueDate;
        contract.categoryId = categoryId;
        contract.accountId = accountId;
        contract.notes = notes;
        contract.status = Status.ACTIVE;
        return contract;
    }

    public void disbursedBy(UUID transactionId) {
        this.disbursementTransactionId = transactionId;
    }

    public void cancel(Instant at, String reason) {
        this.status = Status.CANCELED;
        this.canceledAt = at;
        this.cancelReason = reason;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getName() { return name; }
    public String getLender() { return lender; }
    public BigDecimal getPrincipalAmount() { return principalAmount; }
    public AmortizationSystem getSystem() { return system; }
    public BigDecimal getInterestRate() { return interestRate; }
    public BigDecimal getInstallmentAmount() { return installmentAmount; }
    public int getTotalInstallments() { return totalInstallments; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getFirstDueDate() { return firstDueDate; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getAccountId() { return accountId; }
    public UUID getDisbursementTransactionId() { return disbursementTransactionId; }
    public Status getStatus() { return status; }
    public Instant getCanceledAt() { return canceledAt; }
    public String getCancelReason() { return cancelReason; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
}
