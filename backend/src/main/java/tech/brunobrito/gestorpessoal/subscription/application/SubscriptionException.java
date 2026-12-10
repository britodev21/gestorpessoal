package tech.brunobrito.gestorpessoal.subscription.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros dos planos e da assinatura (docs/architecture.md §10.16). */
public class SubscriptionException extends ApiException {

    private final Map<String, Object> properties;

    private SubscriptionException(HttpStatus status, String title, String detail, Map<String, Object> properties) {
        super(status, title, detail);
        this.properties = Map.copyOf(properties);
    }

    private static SubscriptionException of(HttpStatus status, String title, String detail) {
        return new SubscriptionException(status, title, detail, Map.of());
    }

    @Override
    public Map<String, Object> properties() {
        return properties;
    }

    /** O recurso faz parte do Pro e o espaço está no Grátis (RN-142). */
    static SubscriptionException proRequired(ProFeature feature) {
        return new SubscriptionException(HttpStatus.PAYMENT_REQUIRED, "Recurso do plano Pro",
                "Este recurso faz parte do plano Pro.", Map.of("feature", feature.name()));
    }

    static SubscriptionException notOwner() {
        return of(HttpStatus.FORBIDDEN, "Sem permissão", "Só o dono do espaço assina ou cancela o plano.");
    }

    static SubscriptionException unavailable() {
        return of(HttpStatus.SERVICE_UNAVAILABLE, "Pagamento indisponível", "O pagamento ainda não está disponível.");
    }

    static SubscriptionException courtesy() {
        return of(HttpStatus.CONFLICT, "Pro de cortesia", "Este espaço já tem o Pro como cortesia.");
    }

    static SubscriptionException alreadyPro() {
        return of(HttpStatus.CONFLICT, "Já assinado", "O espaço já assina o Pro.");
    }

    static SubscriptionException nothingToCancel() {
        return of(HttpStatus.CONFLICT, "Sem assinatura", "Não há assinatura para cancelar.");
    }

    static SubscriptionException badSignature() {
        return of(HttpStatus.UNAUTHORIZED, "Assinatura inválida", "O aviso não veio do Mercado Pago.");
    }

    static SubscriptionException providerFailed() {
        return of(HttpStatus.BAD_GATEWAY, "Mercado Pago indisponível",
                "Não foi possível falar com o Mercado Pago. Tente de novo em instantes.");
    }
}
