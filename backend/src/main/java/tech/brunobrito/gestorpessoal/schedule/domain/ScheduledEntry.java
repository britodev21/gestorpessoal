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
 * Lançamento previsto: valor com data prevista que ainda vai sair (a pagar) ou entrar (a receber)
 * (docs/database.md §3.4). Tabela com RLS. Não movimenta saldo (RN-10); nunca é apagado, só cancelado.
 */
@Entity
@Table(name = "scheduled_entries")
public class ScheduledEntry {

    /** Motivo do cancelamento do lançamento de uma fatura sem compras (RN-94). */
    public static final String INVOICE_WITHOUT_ITEMS = "Fatura sem lançamentos";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private EntryDirection direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 30, updatable = false)
    private EntrySourceType sourceType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EntryStatus status;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "financial_account_id")
    private UUID accountId;

    @Column(name = "recurrence_rule_id", updatable = false)
    private UUID recurrenceRuleId;

    @Column(name = "recurrence_date", updatable = false)
    private LocalDate recurrenceDate;

    @Column(name = "installment_id", updatable = false)
    private UUID installmentId;

    @Column(name = "invoice_id", updatable = false)
    private UUID invoiceId;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ScheduledEntry() {
    }

    public static ScheduledEntry create(UUID tenantId, UUID createdBy, EntryDirection direction, String description,
                                        BigDecimal amount, LocalDate dueDate, LocalDate issueDate, UUID categoryId,
                                        UUID accountId, String notes) {
        ScheduledEntry entry = new ScheduledEntry();
        entry.tenantId = tenantId;
        entry.createdBy = createdBy;
        entry.direction = direction;
        entry.sourceType = EntrySourceType.MANUAL;
        entry.status = EntryStatus.PENDING;
        entry.update(description, amount, dueDate, issueDate, categoryId, accountId, notes);
        return entry;
    }

    /** O lançamento a pagar de uma parcela (RN-30, RN-34); o valor e o vencimento podem ser renegociados depois. */
    public static ScheduledEntry fromInstallment(UUID tenantId, UUID createdBy, String description, BigDecimal amount,
                                                 LocalDate dueDate, UUID categoryId, UUID accountId,
                                                 UUID installmentId) {
        ScheduledEntry entry = create(tenantId, createdBy, EntryDirection.OUT, description, amount, dueDate, null,
                categoryId, accountId, null);
        entry.sourceType = EntrySourceType.INSTALLMENT;
        entry.installmentId = installmentId;
        return entry;
    }

    /**
     * O lançamento a pagar de uma fatura de cartão (RN-94): sem categoria nem conta prevista, com o vencimento
     * da fatura e o valor do total dela.
     */
    public static ScheduledEntry fromInvoice(UUID tenantId, UUID createdBy, UUID invoiceId, String description,
                                             BigDecimal amount, LocalDate dueDate) {
        ScheduledEntry entry = new ScheduledEntry();
        entry.tenantId = tenantId;
        entry.createdBy = createdBy;
        entry.direction = EntryDirection.OUT;
        entry.sourceType = EntrySourceType.INVOICE;
        entry.status = EntryStatus.PENDING;
        entry.invoiceId = invoiceId;
        entry.description = description;
        entry.amount = amount;
        entry.dueDate = dueDate;
        return entry;
    }

    /**
     * Acompanha o total da fatura (RN-94): total zero cancela ("Fatura sem lançamentos"), mantendo o último valor;
     * total positivo reabre o cancelado, troca o valor e recalcula a situação pelo já quitado (RN-11). Quem chama
     * garante que o total não fica abaixo do quitado (RN-97).
     */
    public void followInvoice(BigDecimal total, BigDecimal paid, Instant now) {
        if (total.signum() == 0) {
            if (status != EntryStatus.CANCELED) {
                cancel(now, INVOICE_WITHOUT_ITEMS);
            }
            return;
        }
        if (status == EntryStatus.CANCELED) {
            status = EntryStatus.PENDING;
            canceledAt = null;
            cancelReason = null;
        }
        amount = total;
        applyPaid(paid);
    }

    /** A descrição da fatura acompanha o nome do cartão. */
    public void rename(String description) {
        this.description = description;
    }

    /** Substitui os dados editáveis (RN-14); a direção nunca muda. */
    public void update(String description, BigDecimal amount, LocalDate dueDate, LocalDate issueDate, UUID categoryId,
                       UUID accountId, String notes) {
        this.description = description;
        this.amount = amount;
        this.dueDate = dueDate;
        this.issueDate = issueDate;
        this.categoryId = categoryId;
        this.accountId = accountId;
        this.notes = notes;
    }

    /**
     * Recalcula a situação gravada a partir do valor já quitado (RN-11): nada → pendente; parte → parcial;
     * tudo → quitado. Cancelado não muda por aqui (RN-13).
     */
    public void applyPaid(BigDecimal paid) {
        if (status == EntryStatus.CANCELED) {
            return;
        }
        if (paid.signum() == 0) {
            status = EntryStatus.PENDING;
        } else if (paid.compareTo(amount) < 0) {
            status = EntryStatus.PARTIALLY_PAID;
        } else {
            status = EntryStatus.PAID;
        }
    }

    /** Cancela: o restante deixa de ser esperado; as quitações que já existem continuam valendo (RN-13). */
    public void cancel(Instant at, String reason) {
        status = EntryStatus.CANCELED;
        canceledAt = at;
        cancelReason = reason;
    }

    /** Pendente ou parcial: pode ser quitado, editado e cancelado. */
    public boolean isOpen() {
        return status == EntryStatus.PENDING || status == EntryStatus.PARTIALLY_PAID;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public EntryDirection getDirection() { return direction; }
    public EntrySourceType getSourceType() { return sourceType; }
    public EntryStatus getStatus() { return status; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getIssueDate() { return issueDate; }
    public LocalDate getDueDate() { return dueDate; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getAccountId() { return accountId; }
    public UUID getRecurrenceRuleId() { return recurrenceRuleId; }
    public LocalDate getRecurrenceDate() { return recurrenceDate; }
    public UUID getInstallmentId() { return installmentId; }
    public UUID getInvoiceId() { return invoiceId; }
    public String getNotes() { return notes; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCanceledAt() { return canceledAt; }
    public String getCancelReason() { return cancelReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
