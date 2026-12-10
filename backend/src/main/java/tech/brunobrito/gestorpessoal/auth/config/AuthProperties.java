package tech.brunobrito.gestorpessoal.auth.config;

import java.time.Duration;
import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuração de autenticação ({@code app.auth.*}). Ver docs/architecture.md §6.1. */
@ConfigurationProperties("app.auth")
public record AuthProperties(
        String jwtSecret,
        Duration accessTokenTtl,
        Duration refreshTokenTtl,
        Duration refreshReuseGrace,
        Duration passwordResetTtl,
        boolean cookieSecure,
        String frontendBaseUrl) {

    private static final int MIN_SECRET_BYTES = 32;

    public AuthProperties {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalArgumentException("app.auth.jwt-secret (JWT_SECRET) é obrigatório");
        }
        if (Base64.getDecoder().decode(jwtSecret).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("app.auth.jwt-secret deve ter pelo menos 32 bytes em base64");
        }
    }

    public byte[] jwtSecretBytes() {
        return Base64.getDecoder().decode(jwtSecret);
    }
}
