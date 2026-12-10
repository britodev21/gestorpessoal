package tech.brunobrito.gestorpessoal.auth.application;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * Eventos de autenticação no log da aplicação (docs/architecture.md §6.1). Cada evento sai como
 * mensagem legível e como pares chave-valor, que aparecem como campos quando o log estruturado
 * está ligado ({@code logging.structured.format.console}). Nunca registra senha nem e-mail: o
 * e-mail vira uma referência curta (prefixo do SHA-256), suficiente para correlacionar tentativas.
 */
final class AuthEvents {

    private static final Logger log = LoggerFactory.getLogger("tech.brunobrito.gestorpessoal.auth.events");

    private AuthEvents() {
    }

    static void registered(UUID userId) {
        emit("auth.register.success", Map.of("userId", userId));
    }

    static void loginSucceeded(UUID userId, String ip) {
        emit("auth.login.success", fields("userId", userId, "ip", ip));
    }

    static void loginFailed(String reason, String normalizedEmail, String ip) {
        emit("auth.login.failure", fields("reason", reason, "emailRef", emailRef(normalizedEmail), "ip", ip));
    }

    static void loginRateLimited(String normalizedEmail, String ip) {
        emit("auth.login.rate_limited", fields("emailRef", emailRef(normalizedEmail), "ip", ip));
    }

    static void passwordResetRequested(String outcome, String normalizedEmail, String ip) {
        emit("auth.password_reset.requested", fields("outcome", outcome, "emailRef", emailRef(normalizedEmail), "ip", ip));
    }

    static void passwordResetCompleted(UUID userId) {
        emit("auth.password_reset.completed", Map.of("userId", userId));
    }

    static void refreshTokenReuseDetected(UUID userId, UUID familyId) {
        emit("auth.refresh.reuse_detected", fields("userId", userId, "familyId", familyId));
    }

    private static void emit(String event, Map<String, Object> fields) {
        String details = fields.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(" "));
        LoggingEventBuilder builder = log.atInfo().addKeyValue("event", event);
        fields.forEach(builder::addKeyValue);
        builder.setMessage(event + " " + details).log();
    }

    private static Map<String, Object> fields(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put((String) keyValues[i], keyValues[i + 1] == null ? "-" : keyValues[i + 1]);
        }
        return map;
    }

    private static String emailRef(String normalizedEmail) {
        return normalizedEmail == null ? "-" : TokenHashing.sha256Hex(normalizedEmail).substring(0, 12);
    }
}
