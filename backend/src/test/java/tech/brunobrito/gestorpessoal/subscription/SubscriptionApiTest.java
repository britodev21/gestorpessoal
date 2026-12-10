package tech.brunobrito.gestorpessoal.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.notification.application.NotificationJob;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.subscription.application.MercadoPagoClient;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Planos e assinatura (docs/architecture.md §10.16, RN-140 a RN-147). Hoje é 15/01/2027. */
class SubscriptionApiTest extends IntegrationTest {

    private static final String SUBSCRIPTION = "/api/v1/subscription";
    private static final String WEBHOOK = "/api/v1/webhooks/mercadopago";
    /** A chave do webhook no perfil de teste (application-test.yaml). */
    private static final String SECRET = "segredo-do-webhook-de-teste";

    @MockitoBean
    MercadoPagoClient mercadoPago;

    @Autowired
    NotificationJob notificationJob;

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private record Space(RegisteredUser owner, String tenant) {
    }

    private Space space(String name) {
        RegisteredUser owner = registerUser(name);
        return new Space(owner, tenantOf(owner));
    }

    private MvcTestResult send(Space s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.owner(), s.tenant(), body);
    }

    /** Põe o espaço no Grátis, como depois do teste vencido (RN-140). */
    private void makeFree(Space s) {
        UUID tenantId = UUID.fromString(s.tenant());
        TenantContextHolder.callInTenant(tenantId, () -> tx.execute(status -> jdbc.update(
                "insert into subscriptions (tenant_id, plan, status) values (?, 'FREE', 'ACTIVE')", tenantId)));
    }

    private static String sign(String dataId, String requestId, String ts) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + ts + ";";
        return "ts=" + ts + ",v1=" + HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
    }

    private MvcTestResult webhook(String dataId, String signature) {
        return mvc.post().uri(WEBHOOK + "?data.id=" + dataId + "&type=subscription_preapproval")
                .header("x-signature", signature).header("x-request-id", "req-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"subscription_preapproval\",\"data\":{\"id\":\"" + dataId + "\"}}")
                .exchange();
    }

    @Test
    void aNewSpaceTriesTheProWithoutPaymentAvailable() {
        Space s = space("Ana Souza");

        MvcTestResult result = send(s, HttpMethod.GET, SUBSCRIPTION, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.plan").isEqualTo("PRO");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("TRIALING");
        assertThat(result).bodyJson().extractingPath("$.price").isEqualTo("19.90");
        assertThat(result).bodyJson().extractingPath("$.paymentAvailable").isEqualTo(false);
        assertThat(result).bodyJson().extractingPath("$.owner").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$.trialEndsAt").isNotNull();

        MvcTestResult checkout = send(s, HttpMethod.POST, SUBSCRIPTION + "/checkout", null);
        assertThat(checkout).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(checkout).bodyJson().extractingPath("$.detail").isEqualTo("O pagamento ainda não está disponível.");
    }

    @Test
    void theFreePlanBlocksOnlyWhatIsNewInProFeatures() {
        Space s = space("Ana Souza");
        makeFree(s);

        MvcTestResult loan = send(s, HttpMethod.POST, "/api/v1/loans", Map.of("name", "Carro"));
        assertThat(loan).hasStatus(HttpStatus.PAYMENT_REQUIRED);
        assertThat(loan).bodyJson().extractingPath("$.title").isEqualTo("Recurso do plano Pro");
        assertThat(loan).bodyJson().extractingPath("$.detail").isEqualTo("Este recurso faz parte do plano Pro.");
        assertThat(loan).bodyJson().extractingPath("$.feature").isEqualTo("LOANS");
        assertThat(send(s, HttpMethod.POST, "/api/v1/invitations", Map.of("email", "bruno@x.com", "role", "MEMBER")))
                .bodyJson().extractingPath("$.feature").isEqualTo("SHARING");
        assertThat(send(s, HttpMethod.POST, "/api/v1/spending-limits", Map.of("amount", "100")))
                .bodyJson().extractingPath("$.feature").isEqualTo("NOTIFICATIONS");

        assertThat(send(s, HttpMethod.GET, "/api/v1/loans", null)).hasStatus(HttpStatus.OK);
        MvcTestResult plan = send(s, HttpMethod.GET, SUBSCRIPTION, null);
        assertThat(plan).bodyJson().extractingPath("$.plan").isEqualTo("FREE");
        assertThat(plan).bodyJson().extractingPath("$.status").isEqualTo("FREE");
    }

    @Test
    void theDailyNoticesSkipFreeSpaces() {
        Space s = space("Ana Souza");
        String home = categoryIdByName(s.owner(), s.tenant(), "Moradia");
        send(s, HttpMethod.POST, "/api/v1/scheduled-entries", entry("OUT", "Internet", "120", LocalDate.parse("2027-01-15"), home));
        makeFree(s);

        notificationJob.run();

        assertThat(send(s, HttpMethod.GET, "/api/v1/notifications", null)).bodyJson()
                .extractingPath("$.items.length()").isEqualTo(0);
    }

    @Test
    void theOwnerSubscribesAndTheWebhookActivatesThePro() throws Exception {
        Space s = space("Ana Souza");
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createSubscription(anyString(), any(BigDecimal.class), eq(s.owner().email()), eq(s.tenant()),
                eq("http://localhost:5173/plano")))
                .thenReturn(new MercadoPagoClient.Checkout("pre-1", "https://www.mercadopago.com.br/checkout/pre-1"));

        MvcTestResult checkout = send(s, HttpMethod.POST, SUBSCRIPTION + "/checkout", null);

        assertThat(checkout).hasStatus(HttpStatus.OK);
        assertThat(checkout).bodyJson().extractingPath("$.url").isEqualTo("https://www.mercadopago.com.br/checkout/pre-1");
        verify(mercadoPago).createSubscription(anyString(), eq(new BigDecimal("19.90")), anyString(), anyString(), anyString());

        when(mercadoPago.getSubscription("pre-1")).thenReturn(new MercadoPagoClient.RemoteSubscription("pre-1",
                "authorized", s.tenant(), LocalDate.parse("2027-02-15")));
        assertThat(webhook("pre-1", sign("pre-1", "req-1", "1736953200"))).hasStatus(HttpStatus.OK);

        MvcTestResult plan = send(s, HttpMethod.GET, SUBSCRIPTION, null);
        assertThat(plan).bodyJson().extractingPath("$.plan").isEqualTo("PRO");
        assertThat(plan).bodyJson().extractingPath("$.status").isEqualTo("ACTIVE");
        assertThat(plan).bodyJson().extractingPath("$.currentPeriodEnd").isEqualTo("2027-02-15");

        assertThat(send(s, HttpMethod.POST, SUBSCRIPTION + "/checkout", null)).hasStatus(HttpStatus.CONFLICT);
        assertThat(send(s, HttpMethod.POST, SUBSCRIPTION + "/cancel", null)).hasStatus(HttpStatus.OK);
        verify(mercadoPago).cancel("pre-1");
        MvcTestResult canceled = send(s, HttpMethod.GET, SUBSCRIPTION, null);
        assertThat(canceled).bodyJson().extractingPath("$.status").isEqualTo("CANCELED");
        assertThat(canceled).bodyJson().extractingPath("$.plan").isEqualTo("PRO");
    }

    @Test
    void aWebhookWithABadSignatureChangesNothing() {
        Space s = space("Ana Souza");

        MvcTestResult result = webhook("pre-9", "ts=1736953200,v1=" + "0".repeat(64));

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        verify(mercadoPago, never()).getSubscription(anyString());
        assertThat(send(s, HttpMethod.GET, SUBSCRIPTION, null)).bodyJson().extractingPath("$.status").isEqualTo("TRIALING");
    }

    @Test
    void onlyTheOwnerSubscribesOrCancels() {
        Space s = space("Ana Souza");
        RegisteredUser bruno = registerUser("Bruno Lima");
        UUID tenantId = UUID.fromString(s.tenant());
        TenantContextHolder.callInTenant(tenantId, () -> tx.execute(status -> jdbc.update(
                "insert into tenant_members (tenant_id, user_id, role) values (?, ?, 'MEMBER')", tenantId,
                UUID.fromString(String.valueOf(bruno.id())))));

        MvcTestResult result = call(HttpMethod.POST, SUBSCRIPTION + "/checkout", bruno, s.tenant(), null);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Só o dono do espaço assina ou cancela o plano.");
        assertThat(call(HttpMethod.GET, SUBSCRIPTION, bruno, s.tenant(), null)).bodyJson()
                .extractingPath("$.owner").isEqualTo(false);
    }
}
