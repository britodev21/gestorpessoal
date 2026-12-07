package tech.brunobrito.gestorpessoal.support;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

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
}
