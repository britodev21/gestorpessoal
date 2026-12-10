package tech.brunobrito.gestorpessoal.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class DatabaseBaselineTest extends IntegrationTest {

    @Test
    void appRoleIsNotSuperuserNorBypassesRls() {
        var row = jdbc.queryForMap(
                "select current_user as u, rolsuper, rolbypassrls from pg_roles where rolname = current_user");
        assertThat(row)
                .containsEntry("u", "gestor_app")
                .containsEntry("rolsuper", false)
                .containsEntry("rolbypassrls", false);
    }

    @Test
    void currentTenantIsNullWithoutContext() {
        assertThat(jdbc.queryForObject("select app_current_tenant()", UUID.class)).isNull();
    }

    @Test
    void currentTenantIsNullAfterLocalSettingEnds() {
        tx.executeWithoutResult(status -> jdbc.queryForObject(
                "select set_config('app.current_tenant', ?, true)", String.class, UUID.randomUUID().toString()));
        assertThat(jdbc.queryForObject("select app_current_tenant()", UUID.class)).isNull();
    }
}
