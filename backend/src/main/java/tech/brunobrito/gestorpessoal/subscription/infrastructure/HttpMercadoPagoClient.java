package tech.brunobrito.gestorpessoal.subscription.infrastructure;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tech.brunobrito.gestorpessoal.subscription.application.MercadoPagoClient;

/** A API de assinaturas do Mercado Pago (preapproval) por HTTP, com o token de acesso da conta. */
public class HttpMercadoPagoClient implements MercadoPagoClient {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final RestClient rest;
    private final boolean configured;

    public HttpMercadoPagoClient(String baseUrl, String accessToken) {
        this.configured = accessToken != null && !accessToken.isBlank();
        this.rest = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + (accessToken == null ? "" : accessToken))
                .build();
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public Checkout createSubscription(String reason, BigDecimal monthlyAmount, String payerEmail,
                                       String externalReference, String backUrl) {
        Map<String, Object> recurring = new LinkedHashMap<>();
        recurring.put("frequency", 1);
        recurring.put("frequency_type", "months");
        recurring.put("transaction_amount", monthlyAmount);
        recurring.put("currency_id", "BRL");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reason", reason);
        body.put("external_reference", externalReference);
        body.put("payer_email", payerEmail);
        body.put("back_url", backUrl);
        body.put("auto_recurring", recurring);
        body.put("status", "pending");
        Map<String, Object> created = rest.post().uri("/preapproval").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(JSON);
        return new Checkout(String.valueOf(created.get("id")), String.valueOf(created.get("init_point")));
    }

    @Override
    public RemoteSubscription getSubscription(String id) {
        Map<String, Object> found = rest.get().uri("/preapproval/{id}", id).retrieve().body(JSON);
        Object next = found.get("next_payment_date");
        LocalDate nextPayment = next == null ? null : OffsetDateTime.parse(String.valueOf(next)).toLocalDate();
        Object reference = found.get("external_reference");
        return new RemoteSubscription(String.valueOf(found.get("id")), String.valueOf(found.get("status")),
                reference == null ? null : String.valueOf(reference), nextPayment);
    }

    @Override
    public void cancel(String id) {
        rest.put().uri("/preapproval/{id}", id).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "cancelled")).retrieve().toBodilessEntity();
    }
}
