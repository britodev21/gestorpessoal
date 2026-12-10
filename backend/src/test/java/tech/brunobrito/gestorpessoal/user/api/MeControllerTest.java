package tech.brunobrito.gestorpessoal.user.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class MeControllerTest extends IntegrationTest {

    private MvcTestResult get(String uri, RegisteredUser user) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken()).exchange();
    }

    @Test
    void meReturnsAuthenticatedUser() {
        RegisteredUser user = registerUser("Ana Souza");

        MvcTestResult result = get("/api/v1/me", user);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.id")).isEqualTo(user.id().toString());
        assertThat((String) json(result, "$.name")).isEqualTo("Ana Souza");
        assertThat((String) json(result, "$.email")).isEqualTo(user.email());
    }

    @Test
    void myTenantsListsPersonalTenantAsOwner() {
        RegisteredUser user = registerUser("Ana Souza");

        MvcTestResult result = get("/api/v1/me/tenants", user);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((Integer) json(result, "$.length()")).isEqualTo(1);
        assertThat((String) json(result, "$[0].name")).isEqualTo("Finanças de Ana");
        assertThat((String) json(result, "$[0].role")).isEqualTo("OWNER");
        assertThat((String) json(result, "$[0].timezone")).isEqualTo("America/Campo_Grande");
        assertThat((String) json(result, "$[0].tenantId")).isNotBlank();
    }
}
