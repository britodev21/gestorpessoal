package tech.brunobrito.gestorpessoal.subscription.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** A assinatura do espaço (docs/architecture.md §10.16, RN-140 a RN-144). No máximo uma por espaço. */
@Entity
@Table(name = "subscriptions")
public class Subscription {

    public enum Plan {
        FREE,
        PRO
    }

    public enum Status {
        PENDING,
        ACTIVE,
        PAST_DUE,
        CANCELED
    }

    public enum Provider {
        COURTESY,
        MERCADO_PAGO
    }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Plan plan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Provider provider;

    @Column(name = "provider_subscription_id", length = 100)
    private String providerSubscriptionId;

    @Column(name = "trial_ends_at")
    private Instant trialEndsAt;

    @Column(name = "current_period_end")
    private LocalDate currentPeriodEnd;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Subscription() {
    }

    /** O começo do pagamento: o Pro só vale quando o Mercado Pago autorizar; o teste em curso continua (RN-143). */
    public static Subscription checkout(UUID tenantId, String providerSubscriptionId, Instant trialEndsAt) {
        Subscription subscription = new Subscription();
        subscription.tenantId = tenantId;
        subscription.restart(providerSubscriptionId, trialEndsAt);
        return subscription;
    }

    /** Uma nova tentativa de assinar, depois de um cancelamento ou de um pagamento que não foi concluído. */
    public void restart(String newProviderSubscriptionId, Instant trial) {
        this.plan = Plan.PRO;
        this.status = Status.PENDING;
        this.provider = Provider.MERCADO_PAGO;
        this.providerSubscriptionId = newProviderSubscriptionId;
        this.trialEndsAt = trial;
        this.currentPeriodEnd = null;
        this.canceledAt = null;
    }

    public void authorize(LocalDate periodEnd) {
        this.status = Status.ACTIVE;
        this.currentPeriodEnd = periodEnd == null ? currentPeriodEnd : periodEnd;
        this.canceledAt = null;
    }

    public void pastDue() {
        this.status = Status.PAST_DUE;
    }

    public void cancel(Instant at) {
        if (status != Status.CANCELED) {
            this.status = Status.CANCELED;
            this.canceledAt = at;
        }
    }

    public boolean isCourtesy() {
        return provider == Provider.COURTESY;
    }

    public boolean isMercadoPago() {
        return provider == Provider.MERCADO_PAGO;
    }

    public UUID getTenantId() { return tenantId; }
    public Plan getPlan() { return plan; }
    public Status getStatus() { return status; }
    public String getProviderSubscriptionId() { return providerSubscriptionId; }
    public Instant getTrialEndsAt() { return trialEndsAt; }
    public LocalDate getCurrentPeriodEnd() { return currentPeriodEnd; }
}
