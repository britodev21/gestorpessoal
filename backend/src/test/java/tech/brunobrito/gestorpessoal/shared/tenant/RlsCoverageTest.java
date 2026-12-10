package tech.brunobrito.gestorpessoal.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Toda tabela com {@code tenant_id} precisa de RLS habilitado e forçado e da política
 * {@code tenant_isolation} (docs/database.md §4.2). Vale também para as tabelas das próximas fases.
 */
class RlsCoverageTest extends IntegrationTest {

    /** Sem RLS por decisão do design: o login precisa ler o vínculo antes de existir um tenant ativo. */
    private static final List<String> EXEMPT = List.of("tenant_members", "tenant_invitations");

    private static final String TENANT_TABLES = """
            select c.relname
            from pg_class c
            join pg_namespace n on n.oid = c.relnamespace
            join pg_attribute a on a.attrelid = c.oid and a.attname = 'tenant_id' and not a.attisdropped
            where n.nspname = 'public' and c.relkind = 'r'
            """;

    @Test
    void phaseZeroTenantTablesAreDetected() {
        assertThat(jdbc.queryForList(TENANT_TABLES, String.class)).contains("categories", "audit_logs");
    }

    @Test
    void everyTenantTableHasForcedRlsAndTheIsolationPolicy() {
        List<String> unprotected = jdbc.queryForList(TENANT_TABLES + """
                  and not (
                    c.relrowsecurity and c.relforcerowsecurity
                    and exists (
                      select 1 from pg_policies p
                      where p.schemaname = 'public' and p.tablename = c.relname
                        and p.policyname = 'tenant_isolation'
                        and p.qual like '%app_current_tenant()%'
                        and p.with_check like '%app_current_tenant()%'))
                order by 1
                """, String.class);

        assertThat(unprotected).as("tabelas com tenant_id sem RLS forçado e política tenant_isolation")
                .isSubsetOf(EXEMPT);
    }
}
