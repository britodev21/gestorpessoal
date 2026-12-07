package tech.brunobrito.gestorpessoal.auth.api;

import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.auth.application.IssuedRefreshToken;
import tech.brunobrito.gestorpessoal.auth.config.AuthProperties;

/** Cookie do refresh token: HttpOnly, SameSite=Strict, restrito a /api/v1/auth (docs/architecture.md §6.1). */
@Component
public class RefreshCookieFactory {

    public static final String COOKIE_NAME = "refresh_token";
    static final String COOKIE_PATH = "/api/v1/auth";

    private final AuthProperties properties;

    public RefreshCookieFactory(AuthProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie create(IssuedRefreshToken token) {
        return base(token.rawToken()).maxAge(properties.refreshTokenTtl()).build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Strict")
                .path(COOKIE_PATH);
    }
}
