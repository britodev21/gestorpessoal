package tech.brunobrito.gestorpessoal.support;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;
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

    @Autowired
    protected JsonMapper jsonMapper;

    public static final String PASSWORD = "segredo123";

    /** Usuário cadastrado pela API, com os tokens devolvidos no cadastro. */
    public record RegisteredUser(UUID id, String name, String email, String password, String accessToken,
                                 String refreshToken) {
    }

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

    /**
     * POST com corpo JSON. Cada requisição sai de um IP aleatório, para que o limite de tentativas
     * por IP (compartilhado por todo o contexto de teste) não interfira entre testes.
     */
    protected MvcTestResult postJson(String uri, Object body) {
        return mvc.post().uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body))
                .with(request -> {
                    request.setRemoteAddr(randomIp());
                    return request;
                })
                .exchange();
    }

    protected static String randomIp() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
    }

    protected static String body(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        } catch (java.io.UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected static <T> T json(MvcTestResult result, String path) {
        return JsonPath.read(body(result), path);
    }

    /** Id do espaço financeiro pessoal do usuário (o único que ele tem). */
    protected String tenantOf(RegisteredUser user) {
        MvcTestResult result = mvc.get().uri("/api/v1/me/tenants")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken()).exchange();
        assertThat(result).hasStatus(HttpStatus.OK);
        return json(result, "$[0].tenantId");
    }

    /** Requisição autenticada no espaço {@code tenantId}, com corpo JSON opcional. */
    protected MvcTestResult call(HttpMethod method, String uri, RegisteredUser user, String tenantId, Object body) {
        MockMvcRequestBuilder request = mvc.method(method).uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .header("X-Tenant-Id", tenantId);
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(jsonMapper.writeValueAsString(body));
        }
        return request.exchange();
    }

    /** Id de uma categoria do espaço pelo nome (as padrão vêm da cópia do cadastro, RN-60). */
    protected String categoryIdByName(RegisteredUser user, String tenantId, String name) {
        List<String> ids = json(call(HttpMethod.GET, "/api/v1/categories", user, tenantId, null),
                "$[?(@.name == '" + name + "')].id");
        assertThat(ids).hasSize(1);
        return ids.get(0);
    }

    /** Ações de auditoria registradas para a entidade, na ordem em que aconteceram. */
    protected List<String> auditActions(UUID tenantId, UUID entityId) {
        return TenantContextHolder.callInTenant(tenantId, () -> tx.execute(status -> jdbc.queryForList(
                "select action from audit_logs where entity_id = ? order by created_at, id", String.class, entityId)));
    }

    /**
     * Outra transação muda a linha e segura o lock; a requisição concorrente só pode decidir depois
     * que ela terminar. Espera até a requisição estar bloqueada num lock antes de liberar.
     */
    protected MvcTestResult whileRowIsHeld(UUID tenant, String updateSql, UUID rowId, Callable<MvcTestResult> request)
            throws Exception {
        return whileRowIsHeld(tenant, updateSql, new Object[] {rowId}, request);
    }

    /** Como o anterior, com os parâmetros do SQL do holder em {@code sqlArgs}. */
    protected MvcTestResult whileRowIsHeld(UUID tenant, String updateSql, Object[] sqlArgs,
                                           Callable<MvcTestResult> request) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = pool.submit(() -> TenantContextHolder.runInTenant(tenant, () ->
                    tx.executeWithoutResult(status -> {
                        jdbc.update(updateSql, sqlArgs);
                        locked.countDown();
                        try {
                            release.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                    })));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            Future<MvcTestResult> result = pool.submit(request);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (jdbc.queryForObject("select count(*) from pg_locks where not granted", Long.class) == 0) {
                assertThat(System.nanoTime()).as("requisição bloqueada no lock da linha").isLessThan(deadline);
                Thread.sleep(20);
            }
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            return result.get(10, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    /** Entra de novo: o token emitido antes de avançar o relógio já venceu. */
    protected RegisteredUser loginAgain(RegisteredUser user) {
        MvcTestResult result = postJson("/api/v1/auth/login", Map.of("email", user.email(), "password", user.password()));
        assertThat(result).hasStatus(HttpStatus.OK);
        return new RegisteredUser(user.id(), user.name(), user.email(), user.password(), json(result, "$.accessToken"),
                result.getResponse().getCookie("refresh_token").getValue());
    }

    /** Cadastra um usuário pela API com e-mail único e a senha {@link #PASSWORD}. */
    protected RegisteredUser registerUser(String name) {
        String email = "user+" + UUID.randomUUID() + "@x.com";
        MvcTestResult result = postJson("/api/v1/auth/register", Map.of("name", name, "email", email, "password", PASSWORD));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return new RegisteredUser(UUID.fromString(json(result, "$.user.id")), name, email, PASSWORD,
                json(result, "$.accessToken"), result.getResponse().getCookie("refresh_token").getValue());
    }
}
