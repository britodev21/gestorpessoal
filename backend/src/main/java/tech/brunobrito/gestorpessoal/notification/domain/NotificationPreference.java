package tech.brunobrito.gestorpessoal.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** O que uma pessoa recebe num espaço (RN-130). Sem linha gravada, valem os padrões de {@link #defaults}. */
@Entity
@Table(name = "notification_preferences")
public class NotificationPreference {

    public static final int DEFAULT_DAYS_BEFORE = 3;
    public static final int DEFAULT_EVERY_DAYS = 3;

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "due_enabled", nullable = false)
    private boolean dueEnabled;

    @Column(name = "due_days_before", nullable = false)
    private int dueDaysBefore;

    @Column(name = "invoice_summary_enabled", nullable = false)
    private boolean invoiceSummaryEnabled;

    @Column(name = "invoice_summary_every_days", nullable = false)
    private int invoiceSummaryEveryDays;

    @Column(name = "spending_enabled", nullable = false)
    private boolean spendingEnabled;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationPreference() {
    }

    /** Os padrões, ainda não gravados: tudo ligado no app, 3 dias, a cada 3 dias, sem e-mail. */
    public static NotificationPreference defaults(UUID tenantId, UUID userId) {
        NotificationPreference preference = new NotificationPreference();
        preference.tenantId = tenantId;
        preference.userId = userId;
        preference.dueEnabled = true;
        preference.dueDaysBefore = DEFAULT_DAYS_BEFORE;
        preference.invoiceSummaryEnabled = true;
        preference.invoiceSummaryEveryDays = DEFAULT_EVERY_DAYS;
        preference.spendingEnabled = true;
        preference.emailEnabled = false;
        return preference;
    }

    public void change(boolean due, int daysBefore, boolean summary, int everyDays, boolean spending, boolean email) {
        this.dueEnabled = due;
        this.dueDaysBefore = daysBefore;
        this.invoiceSummaryEnabled = summary;
        this.invoiceSummaryEveryDays = everyDays;
        this.spendingEnabled = spending;
        this.emailEnabled = email;
    }

    public UUID getUserId() { return userId; }
    public boolean isDueEnabled() { return dueEnabled; }
    public int getDueDaysBefore() { return dueDaysBefore; }
    public boolean isInvoiceSummaryEnabled() { return invoiceSummaryEnabled; }
    public int getInvoiceSummaryEveryDays() { return invoiceSummaryEveryDays; }
    public boolean isSpendingEnabled() { return spendingEnabled; }
    public boolean isEmailEnabled() { return emailEnabled; }
}
