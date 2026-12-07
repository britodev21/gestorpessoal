package tech.brunobrito.gestorpessoal.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class TenantRequestIsolationTest extends IntegrationTest {

    private String tenantOf(RegisteredUser user) {
        MvcTestResult result = mvc.get().uri("/api/v1/me/tenants")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken()).exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
        return json(result, "$[0].tenantId");
    }

    private MvcTestResult getCategories(RegisteredUser user, String tenantHeader) {
        MockMvcRequestBuilder request = mvc.get().uri("/api/v1/categories")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
        if (tenantHeader != null) {
            request = request.header("X-Tenant-Id", tenantHeader);
        }
        return request.exchange();
    }

    @Test
    void userListsOnlyOwnTenantCategories() {
        RegisteredUser a = registerUser("Ana");
        RegisteredUser b = registerUser("Bruno");

        MvcTestResult resultA = getCategories(a, tenantOf(a));
        MvcTestResult resultB = getCategories(b, tenantOf(b));

        assertThat(resultA).hasStatus(HttpStatus.OK);
        List<String> idsA = json(resultA, "$[*].id");
        List<String> idsB = json(resultB, "$[*].id");
        assertThat(idsA).hasSize(14).doesNotContainAnyElementsOf(idsB);
        assertThat(idsB).hasSize(14);
    }

    @Test
    void otherUsersTenantIsForbidden() {
        RegisteredUser a = registerUser("Ana");
        RegisteredUser b = registerUser("Bruno");

        MvcTestResult result = getCategories(a, tenantOf(b));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat((String) json(result, "$.title")).isEqualTo("Acesso negado a este espaço financeiro");
    }

    @Test
    void missingTenantHeaderIsBadRequest() {
        MvcTestResult result = getCategories(registerUser("Ana"), null);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.title")).isEqualTo("Espaço financeiro não informado");
    }

    @Test
    void malformedTenantHeaderIsBadRequest() {
        MvcTestResult result = getCategories(registerUser("Ana"), "abc");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.title")).isEqualTo("Espaço financeiro inválido");
    }

    @Test
    void unknownTenantIsForbidden() {
        assertThat(getCategories(registerUser("Ana"), UUID.randomUUID().toString())).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void tenantContextIsClearedAfterRequest() {
        RegisteredUser a = registerUser("Ana");

        assertThat(getCategories(a, tenantOf(a))).hasStatus(HttpStatus.OK);

        assertThat(TenantContextHolder.current()).isEmpty();
    }

    @Test
    void categoriesRequireAuthentication() {
        RegisteredUser a = registerUser("Ana");

        MvcTestResult result = mvc.get().uri("/api/v1/categories").header("X-Tenant-Id", tenantOf(a)).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
