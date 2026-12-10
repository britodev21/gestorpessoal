package tech.brunobrito.gestorpessoal.subscription.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.subscription.domain.Subscription;
import tech.brunobrito.gestorpessoal.subscription.infrastructure.SubscriptionRepository;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.user.application.UserService;

/** A tela do plano, assinar e cancelar pelo Mercado Pago e a situação vinda do webhook (RN-143 a RN-146). */
@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);
    private static final String PLAN_PAGE = "/plano";

    /** O que a tela do plano mostra. */
    public record View(String plan, String status, Instant trialEndsAt, LocalDate currentPeriodEnd, String price,
                       boolean paymentAvailable, boolean owner) {
    }

    public record CheckoutView(String url) {
    }

    private final PlanService plans;
    private final SubscriptionRepository subscriptions;
    private final MercadoPagoClient mercadoPago;
    private final TenantService tenants;
    private final UserService users;
    private final Clock clock;
    private final BigDecimal proPrice;
    private final String frontendBaseUrl;

    public SubscriptionService(PlanService plans, SubscriptionRepository subscriptions, MercadoPagoClient mercadoPago,
                               TenantService tenants, UserService users, Clock clock,
                               @Value("${app.plans.pro-price:19.90}") BigDecimal proPrice,
                               @Value("${app.auth.frontend-base-url}") String frontendBaseUrl) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.mercadoPago = mercadoPago;
        this.tenants = tenants;
        this.users = users;
        this.clock = clock;
        this.proPrice = proPrice.setScale(2, RoundingMode.HALF_UP);
        this.frontendBaseUrl = frontendBaseUrl;
    }

    @Transactional(readOnly = true)
    public View view(UUID userId) {
        UUID tenantId = TenantContextHolder.require();
        PlanService.State state = plans.state(tenantId);
        return new View(state.pro() ? "PRO" : "FREE", state.situation().name(), state.trialEndsAt(),
                state.currentPeriodEnd(), proPrice.toPlainString(), mercadoPago.isConfigured(), isOwner(userId, tenantId));
    }

    /** Cria a assinatura mensal no Mercado Pago e devolve o link de pagamento (RN-143). */
    @Transactional
    public CheckoutView checkout(UUID userId) {
        UUID tenantId = TenantContextHolder.require();
        requireOwner(userId, tenantId);
        if (!mercadoPago.isConfigured()) {
            throw SubscriptionException.unavailable();
        }
        PlanService.State state = plans.state(tenantId);
        switch (state.situation()) {
            case COURTESY -> throw SubscriptionException.courtesy();
            case ACTIVE, PAST_DUE -> throw SubscriptionException.alreadyPro();
            default -> { }
        }
        Instant trialEnd = state.trialEndsAt() != null && clock.instant().isBefore(state.trialEndsAt())
                ? state.trialEndsAt() : null;
        MercadoPagoClient.Checkout checkout;
        try {
            checkout = mercadoPago.createSubscription("Gestor Pessoal Pro — " + tenants.tenantName(tenantId), proPrice,
                    users.getUser(userId).email(), tenantId.toString(), frontendBaseUrl + PLAN_PAGE);
        } catch (RuntimeException ex) {
            log.error("Falha ao criar a assinatura no Mercado Pago", ex);
            throw SubscriptionException.providerFailed();
        }
        Subscription subscription = state.subscription()
                .map(existing -> {
                    existing.restart(checkout.id(), trialEnd);
                    return existing;
                })
                .orElseGet(() -> Subscription.checkout(tenantId, checkout.id(), trialEnd));
        subscriptions.save(subscription);
        return new CheckoutView(checkout.initPoint());
    }

    /** Cancela no Mercado Pago; o Pro vale até o fim do período pago (RN-144). */
    @Transactional
    public View cancel(UUID userId) {
        UUID tenantId = TenantContextHolder.require();
        requireOwner(userId, tenantId);
        Subscription subscription = subscriptions.findByTenantId(tenantId)
                .filter(Subscription::isMercadoPago)
                .filter(found -> found.getStatus() != Subscription.Status.CANCELED)
                .orElseThrow(SubscriptionException::nothingToCancel);
        try {
            mercadoPago.cancel(subscription.getProviderSubscriptionId());
        } catch (RuntimeException ex) {
            log.error("Falha ao cancelar a assinatura no Mercado Pago", ex);
            throw SubscriptionException.providerFailed();
        }
        subscription.cancel(clock.instant());
        subscriptions.flush();
        return view(userId);
    }

    /**
     * Aplica a situação lida da API do Mercado Pago à assinatura do espaço do contexto (RN-144). Uma assinatura
     * antiga, que não é mais a do espaço, é ignorada.
     */
    @Transactional
    public void applyRemote(MercadoPagoClient.RemoteSubscription remote) {
        subscriptions.findByTenantId(TenantContextHolder.require())
                .filter(subscription -> remote.id().equals(subscription.getProviderSubscriptionId()))
                .ifPresent(subscription -> {
                    switch (remote.status()) {
                        case "authorized" -> subscription.authorize(remote.nextPaymentDate());
                        case "paused" -> subscription.pastDue();
                        case "cancelled" -> subscription.cancel(clock.instant());
                        default -> { }
                    }
                });
    }

    private boolean isOwner(UUID userId, UUID tenantId) {
        return tenants.isOwner(userId, tenantId);
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        if (!isOwner(userId, tenantId)) {
            throw SubscriptionException.notOwner();
        }
    }
}
