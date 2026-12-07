package tech.brunobrito.gestorpessoal.auth.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.auth.application.PasswordResetNotifier;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class PasswordResetTest extends IntegrationTest {

    private static final String FORGOT = "/api/v1/auth/password/forgot";
    private static final String RESET = "/api/v1/auth/password/reset";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String NEW_PASSWORD = "novaSenha456";

    @MockitoBean
    PasswordResetNotifier notifier;

    private URI requestLink(RegisteredUser user) {
        assertThat(postJson(FORGOT, Map.of("email", user.email()))).hasStatus(HttpStatus.ACCEPTED);
        ArgumentCaptor<URI> link = ArgumentCaptor.forClass(URI.class);
        verify(notifier).sendResetLink(eq(user.email()), eq(user.name()), link.capture());
        return link.getValue();
    }

    private static String tokenOf(URI link) {
        return link.getQuery().substring("token=".length());
    }

    private MvcTestResult reset(String token, String newPassword) {
        return postJson(RESET, Map.of("token", token, "newPassword", newPassword));
    }

    @Test
    void forgotReturnsSameResponseForUnknownEmail() {
        RegisteredUser user = registerUser("Ana");

        MvcTestResult known = postJson(FORGOT, Map.of("email", user.email()));
        MvcTestResult unknown = postJson(FORGOT, Map.of("email", "ninguem+" + UUID.randomUUID() + "@x.com"));

        assertThat(known).hasStatus(HttpStatus.ACCEPTED);
        assertThat(unknown).hasStatus(HttpStatus.ACCEPTED);
        assertThat(body(unknown)).isEqualTo(body(known));
        verify(notifier).sendResetLink(eq(user.email()), eq("Ana"), any());
        verifyNoMoreInteractions(notifier);
    }

    @Test
    void resetLinkPointsToFrontendPage() {
        URI link = requestLink(registerUser("Ana"));

        assertThat(link.toString()).startsWith("http://localhost:5173/redefinir-senha?token=");
        assertThat(tokenOf(link)).hasSizeGreaterThanOrEqualTo(43);
    }

    @Test
    void resetChangesPasswordAndRevokesSessions() {
        RegisteredUser user = registerUser("Ana");
        String token = tokenOf(requestLink(user));

        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(postJson(LOGIN, Map.of("email", user.email(), "password", user.password()))).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(postJson(LOGIN, Map.of("email", user.email(), "password", NEW_PASSWORD))).hasStatus(HttpStatus.OK);
        assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", user.refreshToken())).exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void resetTokenIsSingleUse() {
        String token = tokenOf(requestLink(registerUser("Ana")));
        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult second = reset(token, "outraSenha789");

        assertThat(second).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(second).bodyJson().extractingPath("$.title").isEqualTo("Link inválido ou expirado");
    }

    @Test
    void resetTokenExpiresAfterOneHour() {
        String token = tokenOf(requestLink(registerUser("Ana")));
        clock.advance(Duration.ofMinutes(61));

        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void weakNewPasswordIsRejectedAndTokenStaysUsable() {
        String token = tokenOf(requestLink(registerUser("Ana")));

        MvcTestResult weak = reset(token, "1234567");

        assertThat(weak).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(weak).bodyJson().extractingPath("$.detail").asString().contains("8 caracteres");
        assertThat(reset(token, NEW_PASSWORD)).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void forgotEmailLimitIsSilent() {
        RegisteredUser user = registerUser("Ana");

        for (int i = 0; i < 4; i++) {
            assertThat(postJson(FORGOT, Map.of("email", user.email()))).hasStatus(HttpStatus.ACCEPTED);
        }

        verify(notifier, times(3)).sendResetLink(eq(user.email()), eq("Ana"), any());
    }
}
