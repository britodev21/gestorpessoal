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
 * Regra de recorrência: gera lançamentos previstos na direção dela (docs/database.md §3.5, RN-20 a RN-26).
 * Tabela com RLS. Direção, frequência, intervalo e início nunca mudam (RN-25); a regra é encerrada, nunca
 * excluída.
 */
@Entity
@Table(name = "recurrence_rules")
public class RecurrenceRule {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private EntryDirection direction;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "financial_account_id")
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private RecurrenceFrequency frequency;

    @Column(name = "interval_count", nullable = false, updatable = false)
    private int intervalCount;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "next_occurrence")
    private LocalDate nextOccurrence;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RecurrenceRule() {
    }

    public static RecurrenceRule create(UUID tenantId, UUID createdBy, EntryDirection direction, String description,
                                        BigDecimal amount, UUID categoryId, UUID accountId,
                                        RecurrenceFrequency frequency, int intervalCount, LocalDate startDate,
                                        LocalDate endDate) {
        RecurrenceRule rule = new RecurrenceRule();
        rule.tenantId = tenantId;
        rule.createdBy = createdBy;
        rule.direction = direction;
        rule.frequency = frequency;
        rule.intervalCount = intervalCount;
        rule.startDate = startDate;
        rule.active = true;
        rule.update(description, amount, categoryId, accountId, endDate);
        return rule;
    }

    /** O que pode mudar depois de criada (RN-25). */
    public void update(String description, BigDecimal amount, UUID categoryId, UUID accountId, LocalDate endDate) {
        this.description = description;
        this.amount = amount;
        this.categoryId = categoryId;
        this.accountId = accountId;
        this.endDate = endDate;
    }

    /** A próxima data ainda não gerada; nula quando a regra terminou (RN-23). */
    public void moveNext(LocalDate next) {
        this.nextOccurrence = next;
    }

    /** Encerra: a geração para de vez (RN-26). */
    public void end() {
        active = false;
        nextOccurrence = null;
    }

    public RecurrenceSchedule schedule() {
        return new RecurrenceSchedule(frequency, intervalCount, startDate, endDate);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public EntryDirection getDirection() { return direction; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getAccountId() { return accountId; }
    public RecurrenceFrequency getFrequency() { return frequency; }
    public int getIntervalCount() { return intervalCount; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public LocalDate getNextOccurrence() { return nextOccurrence; }
    public boolean isActive() { return active; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
