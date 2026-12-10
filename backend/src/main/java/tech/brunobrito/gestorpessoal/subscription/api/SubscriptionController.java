package tech.brunobrito.gestorpessoal.subscription.api;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.subscription.application.MercadoPagoWebhook;
import tech.brunobrito.gestorpessoal.subscription.application.SubscriptionService;

/** O plano do espaço ativo, assinar e cancelar, e o webhook público do Mercado Pago (docs/architecture.md §10.16). */
@RestController
public class SubscriptionController {

    static final String SUBSCRIPTION = "/api/v1/subscription";
    static final String WEBHOOK = "/api/v1/webhooks/mercadopago";

    private final SubscriptionService service;
    private final MercadoPagoWebhook webhook;

    public SubscriptionController(SubscriptionService service, MercadoPagoWebhook webhook) {
        this.service = service;
        this.webhook = webhook;
    }

    private static UUID userOf(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    @GetMapping(SUBSCRIPTION)
    SubscriptionService.View view(@AuthenticationPrincipal Jwt jwt) {
        return service.view(userOf(jwt));
    }

    @PostMapping(SUBSCRIPTION + "/checkout")
    SubscriptionService.CheckoutView checkout(@AuthenticationPrincipal Jwt jwt) {
        return service.checkout(userOf(jwt));
    }

    @PostMapping(SUBSCRIPTION + "/cancel")
    SubscriptionService.View cancel(@AuthenticationPrincipal Jwt jwt) {
        return service.cancel(userOf(jwt));
    }

    /** O Mercado Pago manda o id em {@code data.id} e o tópico em {@code type}; o corpo não é usado (RN-145). */
    @PostMapping(WEBHOOK)
    ResponseEntity<Void> mercadoPago(@RequestParam(name = "data.id", required = false) String dataId,
                                     @RequestParam(name = "type", required = false) String type,
                                     @RequestHeader(name = "x-signature", required = false) String signature,
                                     @RequestHeader(name = "x-request-id", required = false) String requestId) {
        webhook.receive(dataId, type, signature, requestId);
        return ResponseEntity.ok().build();
    }
}
