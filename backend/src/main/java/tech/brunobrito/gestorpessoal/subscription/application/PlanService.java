package tech.brunobrito.gestorpessoal.subscription.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.subscription.domain.Subscription;
import tech.brunobrito.gestorpessoal.subscription.infrastructure.SubscriptionRepository;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/**
 * O plano em vigor de um espaço (RN-140 a RN-144) e o bloqueio dos recursos Pro no Grátis (RN-142). É a interface
 * pública do módulo para os outros módulos.
 */
@Service
public class PlanService {

    /** Depois do fim do período, quem está com o pagamento atrasado continua no Pro por estes dias (RN-144). */
    static final int GRACE_DAYS = 3;

    /** Como a tela mostra a situação. */
    public enum Situation {
        TRIALING,
        COURTESY,
        ACTIVE,
        PAST_DUE,
        CANCELED,
        FREE
    }

    /** O plano em vigor, a situação e as datas que a explicam. */
    public record State(boolean pro, Situation situation, Instant trialEndsAt, LocalDate currentPeriodEnd,
                        Optional<Subscription> subscription) {
    }

    private final SubscriptionRepository subscriptions;
    private final TenantService tenants;
    private final Clock clock;
    private final int trialDays;

    public PlanService(SubscriptionRepository subscriptions, TenantService tenants, Clock clock,
                       @Value("${app.plans.trial-days:14}") int trialDays) {
        this.subscriptions = subscriptions;
        this.tenants = tenants;
        this.clock = clock;
        this.trialDays = trialDays;
    }

    /** Lança 402 se o espaço do contexto estiver no Grátis (RN-142). */
    @Transactional(readOnly = true)
    public void requirePro(ProFeature feature) {
        if (!isPro(TenantContextHolder.require())) {
            throw SubscriptionException.proRequired(feature);
        }
    }

    @Transactional(readOnly = true)
    public boolean isPro(UUID tenantId) {
        return state(tenantId).pro();
    }

    @Transactional(readOnly = true)
    public State state(UUID tenantId) {
        Optional<Subscription> found = subscriptions.findByTenantId(tenantId);
        Instant now = clock.instant();
        LocalDate today = tenants.today(tenantId);
        Instant trialEnd = found.map(Subscription::getTrialEndsAt)
                .orElseGet(() -> found.isEmpty() ? trialEnd(tenantId) : null);
        boolean onTrial = trialEnd != null && now.isBefore(trialEnd);
        if (found.isEmpty()) {
            return new State(onTrial, onTrial ? Situation.TRIALING : Situation.FREE, trialEnd, null, found);
        }
        Subscription subscription = found.get();
        LocalDate periodEnd = subscription.getCurrentPeriodEnd();
        if (subscription.getPlan() == Subscription.Plan.FREE) {
            return new State(false, Situation.FREE, null, null, found);
        }
        if (subscription.isCourtesy()) {
            return new State(true, Situation.COURTESY, null, null, found);
        }
        return switch (subscription.getStatus()) {
            case ACTIVE -> new State(true, Situation.ACTIVE, trialEnd, periodEnd, found);
            case PAST_DUE -> periodEnd != null && today.isBefore(periodEnd.plusDays(GRACE_DAYS))
                    ? new State(true, Situation.PAST_DUE, trialEnd, periodEnd, found)
                    : trialOrFree(onTrial, trialEnd, periodEnd, found);
            case CANCELED -> periodEnd != null && today.isBefore(periodEnd)
                    ? new State(true, Situation.CANCELED, trialEnd, periodEnd, found)
                    : trialOrFree(onTrial, trialEnd, periodEnd, found);
            case PENDING -> trialOrFree(onTrial, trialEnd, periodEnd, found);
        };
    }

    /** O fim do teste de um espaço sem assinatura: a criação mais os dias de teste (RN-140). */
    Instant trialEnd(UUID tenantId) {
        return tenants.createdAt(tenantId).plus(Duration.ofDays(trialDays));
    }

    private static State trialOrFree(boolean onTrial, Instant trialEnd, LocalDate periodEnd,
                                     Optional<Subscription> found) {
        return new State(onTrial, onTrial ? Situation.TRIALING : Situation.FREE, trialEnd, periodEnd, found);
    }
}
