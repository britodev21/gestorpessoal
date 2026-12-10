package tech.brunobrito.gestorpessoal.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class RefreshAndLogoutTest extends IntegrationTest {

    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String LOGOUT = "/api/v1/auth/logout";

    @Autowired
    JwtDecoder jwtDecoder;

    private MvcTestResult postWithCookie(String uri, String refreshToken) {
        return mvc.post().uri(uri).cookie(new Cookie("refresh_token", refreshToken)).exchange();
    }

    @Test
    void refreshReturnsNewAccessTokenAndRotatesCookie() {
        RegisteredUser user = registerUser("Ana");

        MvcTestResult result = postWithCookie(REFRESH, user.refreshToken());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result.getResponse().getCookie("refresh_token").getValue()).isNotEqualTo(user.refreshToken());
        String accessToken = json(result, "$.accessToken");
        assertThat(jwtDecoder.decode(accessToken).getSubject()).isEqualTo(user.id().toString());
        assertThat(result).bodyJson().extractingPath("$.user.email").isEqualTo(user.email());
    }

    @Test
    void refreshWithoutCookieReturns401() {
        MvcTestResult result = mvc.post().uri(REFRESH).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Sessão expirada");
    }

    @Test
    void logoutRevokesTokenAndClearsCookie() {
        RegisteredUser user = registerUser("Ana");

        MvcTestResult logout = postWithCookie(LOGOUT, user.refreshToken());

        assertThat(logout).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("refresh_token=").contains("Max-Age=0");
        assertThat(postWithCookie(REFRESH, user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void logoutWithoutCookieStillSucceeds() {
        assertThat(mvc.post().uri(LOGOUT).exchange()).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void refreshForBlockedUserReturns401() {
        RegisteredUser user = registerUser("Ana");
        jdbc.update("update users set status = 'BLOCKED' where id = ?", user.id());

        assertThat(postWithCookie(REFRESH, user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
