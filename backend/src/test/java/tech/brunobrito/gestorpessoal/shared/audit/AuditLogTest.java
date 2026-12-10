package tech.brunobrito.gestorpessoal.shared.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.IllegalTransactionStateException;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Registro de auditoria das operações financeiras (RN-70). */
class AuditLogTest extends IntegrationTest {

    @Autowired
    AuditLog auditLog;

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateAs(UUID userId) {
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject(userId.toString()).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private Map<String, Object> onlyAuditRowOf(UUID tenant) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status -> jdbc.queryForMap("""
                select user_id, action, entity_type, entity_id,
                       changes->'before'->>'active' as before_active, changes->'after'->>'active' as after_active
                from audit_logs""")));
    }

    @Test
    void recordsChangesWithUserInsideTenantTransaction() {
        UUID tenant = newTenant();
        UUID user = newUser();
        UUID entity = UUID.randomUUID();
        authenticateAs(user);

        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status ->
                auditLog.record("CATEGORY", entity, "ARCHIVE", Map.of("active", true), Map.of("active", false))));

        Map<String, Object> row = onlyAuditRowOf(tenant);
        assertThat(row.get("user_id")).isEqualTo(user);
        assertThat(row.get("action")).isEqualTo("ARCHIVE");
        assertThat(row.get("entity_type")).isEqualTo("CATEGORY");
        assertThat(row.get("entity_id")).isEqualTo(entity);
        assertThat(row.get("before_active")).isEqualTo("true");
        assertThat(row.get("after_active")).isEqualTo("false");
    }

    @Test
    void recordsNullUserWithoutAuthentication() {
        UUID tenant = newTenant();

        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status ->
                auditLog.record("CATEGORY", UUID.randomUUID(), "DELETE", Map.of("name", "x"), null)));

        assertThat(onlyAuditRowOf(tenant).get("user_id")).isNull();
    }

    @Test
    void requiresTransaction() {
        UUID tenant = newTenant();

        assertThatThrownBy(() -> TenantContextHolder.runInTenant(tenant, () ->
                auditLog.record("CATEGORY", UUID.randomUUID(), "DELETE", null, null)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
