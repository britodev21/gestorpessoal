package tech.brunobrito.gestorpessoal.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Eventos de autenticação vão para o log da aplicação (docs/architecture.md §6.1), sem senha nem e-mail. */
@ExtendWith(OutputCaptureExtension.class)
class AuthEventLoggingTest extends IntegrationTest {

    private static final String LOGIN = "/api/v1/auth/login";

    @Test
    void successfulLoginIsLogged(CapturedOutput output) {
        RegisteredUser user = registerUser("Ana");

        assertThat(postJson(LOGIN, Map.of("email", user.email(), "password", user.password()))).hasStatus(HttpStatus.OK);

        assertThat(output).contains("auth.login.success").contains(user.id().toString());
    }

    @Test
    void failedLoginIsLoggedWithoutPasswordOrEmail(CapturedOutput output) {
        RegisteredUser user = registerUser("Ana");

        assertThat(postJson(LOGIN, Map.of("email", user.email(), "password", "senha-errada-123")))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output).contains("auth.login.failure").contains("wrong_password")
                .doesNotContain("senha-errada-123");
        assertThat(lines(output, "auth.login.failure")).doesNotContain(user.email());
    }

    @Test
    void passwordResetRequestAndCompletionAreLogged(CapturedOutput output) {
        RegisteredUser user = registerUser("Ana");

        assertThat(postJson("/api/v1/auth/password/forgot", Map.of("email", user.email()))).hasStatus(HttpStatus.ACCEPTED);
        Matcher link = Pattern.compile("redefinir-senha[?]token=([A-Za-z0-9_-]+)").matcher(output.getOut());
        assertThat(link.find()).isTrue();
        assertThat(postJson("/api/v1/auth/password/reset", Map.of("token", link.group(1), "newPassword", "novaSenha456")))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(output).contains("auth.password_reset.requested").contains("auth.password_reset.completed");
    }

    @Test
    void refreshTokenReuseIsLogged(CapturedOutput output) {
        RegisteredUser user = registerUser("Ana");
        assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", user.refreshToken())).exchange())
                .hasStatus(HttpStatus.OK);
        clock.advance(Duration.ofSeconds(31));

        assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", user.refreshToken())).exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);

        assertThat(output).contains("auth.refresh.reuse_detected").contains(user.id().toString());
    }

    private static String lines(CapturedOutput output, String event) {
        return output.getOut().lines().filter(line -> line.contains(event)).reduce("", (a, b) -> a + b + "\n");
    }
}
