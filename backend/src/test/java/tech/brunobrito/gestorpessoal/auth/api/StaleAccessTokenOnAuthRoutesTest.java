package tech.brunobrito.gestorpessoal.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * O navegador pode mandar um token de acesso expirado junto com o cookie. As rotas de
 * autenticação ignoram o header Authorization: o que vale nelas é o cookie.
 */
class StaleAccessTokenOnAuthRoutesTest extends IntegrationTest {

    private static final String STALE_BEARER = "Bearer token-expirado-ou-invalido";

    @Test
    void refreshWorksEvenWithAStaleBearerHeader() {
        RegisteredUser user = registerUser("Ana");

        var result = mvc.post().uri("/api/v1/auth/refresh")
                .header(HttpHeaders.AUTHORIZATION, STALE_BEARER)
                .cookie(new Cookie("refresh_token", user.refreshToken()))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
    }

    @Test
    void logoutRevokesTheSessionEvenWithAStaleBearerHeader() {
        RegisteredUser user = registerUser("Ana");

        var logout = mvc.post().uri("/api/v1/auth/logout")
                .header(HttpHeaders.AUTHORIZATION, STALE_BEARER)
                .cookie(new Cookie("refresh_token", user.refreshToken()))
                .exchange();

        assertThat(logout).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", user.refreshToken())).exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void protectedRoutesStillRejectAStaleBearerHeader() {
        assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, STALE_BEARER).exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
