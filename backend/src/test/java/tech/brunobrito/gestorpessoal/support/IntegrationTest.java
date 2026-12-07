package tech.brunobrito.gestorpessoal.support;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/**
 * Base dos testes de integração: PostgreSQL real (banco gestorpessoal_test),
 * conexão da aplicação com o papel gestor_app.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestDatabaseConfig.class)
public abstract class IntegrationTest {

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected TransactionTemplate tx;

    @Autowired
    protected MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** Cria um usuário diretamente na tabela e devolve o id. */
    protected UUID newUser() {
        return jdbc.queryForObject("insert into users (name, email, password_hash) values ('Ana', ?, 'x') returning id",
                UUID.class, "ana+" + UUID.randomUUID() + "@x.com");
    }

    /** SQLSTATE 42501: permissão negada ou violação de política de RLS. */
    protected static final String INSUFFICIENT_PRIVILEGE = "42501";

    /** Verifica o código SQLSTATE do erro, independente do idioma das mensagens do servidor. */
    protected static void assertSqlState(String expectedState, ThrowingCallable call) {
        assertThatThrownBy(call)
                .hasRootCauseInstanceOf(SQLException.class)
                .satisfies(e -> {
                    Throwable root = e;
                    while (root.getCause() != null) {
                        root = root.getCause();
                    }
                    org.assertj.core.api.Assertions.assertThat(((SQLException) root).getSQLState())
                            .isEqualTo(expectedState);
                });
    }

    /** Cria um tenant diretamente na tabela (sem RLS) e devolve o id. */
    protected UUID newTenant() {
        return jdbc.queryForObject("insert into tenants (name) values (?) returning id", UUID.class,
                "Tenant " + UUID.randomUUID());
    }

    /** Insere uma categoria de despesa no tenant, dentro de uma transação com o contexto do tenant. */
    protected void insertCategoryIn(UUID tenantId, String name) {
        TenantContextHolder.runInTenant(tenantId, () -> tx.executeWithoutResult(status -> jdbc.update(
                "insert into categories (tenant_id, name, category_type, color, icon) values (?, ?, 'EXPENSE', '#000000', 'tag')",
                tenantId, name)));
    }

    /** Nomes das categorias visíveis no contexto do tenant, em ordem alfabética. */
    protected List<String> namesIn(UUID tenantId) {
        return TenantContextHolder.callInTenant(tenantId, () -> tx.execute(status ->
                jdbc.queryForList("select name from categories order by name", String.class)));
    }

    protected long countCategoriesWithoutContext() {
        return tx.execute(status -> jdbc.queryForObject("select count(*) from categories", Long.class));
    }
}
