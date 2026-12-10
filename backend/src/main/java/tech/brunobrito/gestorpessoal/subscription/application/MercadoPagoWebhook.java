package tech.brunobrito.gestorpessoal.subscription.application;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/**
 * Recebe os avisos do Mercado Pago (RN-145): confere a assinatura {@code x-signature}, lê a assinatura na API e a
 * aplica com o espaço da referência no contexto. Sem transação própria: o espaço entra no contexto antes da
 * transação de {@link SubscriptionService#applyRemote}.
 */
@Component
public class MercadoPagoWebhook {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoWebhook.class);
    private static final String SUBSCRIPTION_TOPIC = "subscription_preapproval";

    private final MercadoPagoClient mercadoPago;
    private final SubscriptionService subscriptions;
    private final String secret;

    public MercadoPagoWebhook(MercadoPagoClient mercadoPago, SubscriptionService subscriptions,
                              @Value("${app.mercadopago.webhook-secret:}") String secret) {
        this.mercadoPago = mercadoPago;
        this.subscriptions = subscriptions;
        this.secret = secret;
    }

    public void receive(String dataId, String type, String signature, String requestId) {
        if (dataId == null || dataId.isBlank() || !validSignature(dataId, signature, requestId)) {
            throw SubscriptionException.badSignature();
        }
        if (type != null && !SUBSCRIPTION_TOPIC.equals(type)) {
            return;
        }
        MercadoPagoClient.RemoteSubscription remote = mercadoPago.getSubscription(dataId);
        UUID tenantId;
        try {
            tenantId = UUID.fromString(remote.externalReference());
        } catch (IllegalArgumentException | NullPointerException ex) {
            log.warn("Assinatura {} do Mercado Pago sem a referência de um espaço", dataId);
            return;
        }
        TenantContextHolder.callInTenant(tenantId, () -> {
            subscriptions.applyRemote(remote);
            return null;
        });
    }

    /**
     * "ts=...,v1=..." é o HMAC-SHA256, com a chave secreta, de "id:{data.id};request-id:{x-request-id};ts:{ts};"
     * (sem a parte do request-id quando o header não vem). O id alfanumérico vai em minúsculas.
     */
    boolean validSignature(String dataId, String signature, String requestId) {
        if (secret == null || secret.isBlank() || signature == null) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String part : signature.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2 && pair[0].equals("ts")) ts = pair[1];
            if (pair.length == 2 && pair[0].equals("v1")) v1 = pair[1];
        }
        if (ts == null || v1 == null) {
            return false;
        }
        String id = dataId.matches("[A-Za-z0-9]+") ? dataId.toLowerCase(Locale.ROOT) : dataId;
        String manifest = "id:" + id + ";" + (requestId == null || requestId.isBlank() ? "" : "request-id:" + requestId + ";")
                + "ts:" + ts + ";";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)))
                    .getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expected, v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("HMAC-SHA256 indisponível", ex);
        }
    }
}
