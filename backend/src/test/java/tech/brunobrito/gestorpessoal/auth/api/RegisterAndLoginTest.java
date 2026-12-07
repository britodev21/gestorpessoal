package tech.brunobrito.gestorpessoal.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class RegisterAndLoginTest extends IntegrationTest {

    private static final String REGISTER = "/api/v1/auth/register";
    private static final String LOGIN = "/api/v1/auth/login";

    @Test
    void registerCreatesUserTenantOwnerAndDefaultCategories() {
        String email = "ana+" + UUID.randomUUID() + "@x.com";

        MvcTestResult result = postJson(REGISTER, Map.of("name", "Ana Souza", "email", email, "password", "segredo123"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
        assertThat(result).bodyJson().extractingPath("$.expiresIn").isEqualTo(900);
        assertThat(result).bodyJson().extractingPath("$.user.email").isEqualTo(email);
        assertThat(result).bodyJson().extractingPath("$.user.name").isEqualTo("Ana Souza");
        assertThat((String) json(result, "$.accessToken")).isNotBlank();

        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getMaxAge()).isEqualTo(2_592_000);
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("SameSite=Strict");

        UUID userId = UUID.fromString(json(result, "$.user.id"));
        var member = jdbc.queryForMap("""
                select tm.tenant_id, tm.role, tm.status, t.name
                from tenant_members tm join tenants t on t.id = tm.tenant_id
                where tm.user_id = ?""", userId);
        assertThat(member).containsEntry("role", "OWNER").containsEntry("status", "ACTIVE")
                .containsEntry("name", "Finanças de Ana");
        assertThat(namesIn((UUID) member.get("tenant_id"))).hasSize(14);
    }

    @Test
    void emailIsNormalizedAndDuplicateIsRejectedRegardlessOfCase() {
        String local = "bia" + UUID.randomUUID().toString().substring(0, 8);

        MvcTestResult first = postJson(REGISTER, Map.of("name", "Bia", "email", "  " + local.toUpperCase() + "@Email.com ",
                "password", "segredo123"));
        assertThat(first).hasStatus(HttpStatus.CREATED);
        assertThat(first).bodyJson().extractingPath("$.user.email").isEqualTo(local + "@email.com");

        MvcTestResult duplicate = postJson(REGISTER, Map.of("name", "Bia", "email", local + "@EMAIL.com", "password", "segredo123"));
        assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
        assertThat(duplicate).bodyJson().extractingPath("$.title").isEqualTo("E-mail já cadastrado");

        MvcTestResult login = postJson(LOGIN, Map.of("email", "  " + local.toUpperCase() + "@EMAIL.COM ", "password", "segredo123"));
        assertThat(login).hasStatus(HttpStatus.OK);
    }

    @Test
    void shortPasswordIsRejected() {
        MvcTestResult result = postJson(REGISTER, Map.of("name", "Ana", "email", "a+" + UUID.randomUUID() + "@x.com",
                "password", "1234567"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("8 caracteres");
    }

    @Test
    void passwordOverSeventyTwoBytesIsRejected() {
        MvcTestResult result = postJson(REGISTER, Map.of("name", "Ana", "email", "a+" + UUID.randomUUID() + "@x.com",
                "password", "ç".repeat(40)));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("A senha é longa demais.");
    }

    @Test
    void invalidFieldsReturnFieldErrors() {
        MvcTestResult result = postJson(REGISTER, Map.of("name", "", "email", "nao-e-email", "password", "segredo123"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Dados inválidos");
        assertThat(result).bodyJson().extractingPath("$.errors.email").isNotNull();
        assertThat(result).bodyJson().extractingPath("$.errors.name").isNotNull();
    }

    @Test
    void loginWithWrongPasswordReturnsGeneric401() {
        RegisteredUser user = registerUser("Ana");

        MvcTestResult wrongPassword = postJson(LOGIN, Map.of("email", user.email(), "password", "outra-senha"));
        MvcTestResult unknownEmail = postJson(LOGIN, Map.of("email", "ninguem+" + UUID.randomUUID() + "@x.com",
                "password", "outra-senha"));

        assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPassword).bodyJson().extractingPath("$.title").isEqualTo("E-mail ou senha inválidos");
        assertThat(unknownEmail).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(body(unknownEmail)).isEqualTo(body(wrongPassword));
    }

    @Test
    void loginIsRateLimitedPerEmail() {
        RegisteredUser user = registerUser("Ana");

        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(postJson(LOGIN, Map.of("email", user.email(), "password", "errada"))).hasStatus(HttpStatus.UNAUTHORIZED);
        }
        MvcTestResult blocked = postJson(LOGIN, Map.of("email", user.email(), "password", user.password()));

        assertThat(blocked).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
    }

    @Test
    void protectedEndpointRequiresToken() {
        assertThat(mvc.get().uri("/api/v1/me").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
