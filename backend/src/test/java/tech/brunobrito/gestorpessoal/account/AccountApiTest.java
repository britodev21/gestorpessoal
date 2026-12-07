package tech.brunobrito.gestorpessoal.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;
import tech.brunobrito.gestorpessoal.support.ReferencingTable;

/** API de contas financeiras (docs/architecture.md §10.2, RN-01, RN-03, RN-62, RN-70). */
class AccountApiTest extends IntegrationTest {

    private static final String ACCOUNTS = "/api/v1/accounts";

    @Autowired
    Environment env;

    /** Usuário com o espaço financeiro pessoal. */
    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private static Map<String, Object> account(String name, String type, String initialBalance) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("type", type);
        body.put("initialBalance", initialBalance);
        return body;
    }

    /** Cria a conta e devolve o id. */
    private String create(Session s, String name, String initialBalance) {
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, account(name, "BANK", initialBalance));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    /** Valor de um campo do JSON de auditoria ({@code changes -> side -> field}) da única linha da entidade. */
    private String auditField(UUID tenantId, UUID entityId, String side, String field) {
        return TenantContextHolder.callInTenant(tenantId, () -> tx.execute(status -> jdbc.queryForObject(
                "select changes -> ? ->> ? from audit_logs where entity_id = ?", String.class, side, field, entityId)));
    }

    private List<String> names(Session s) {
        return json(send(s, HttpMethod.GET, ACCOUNTS, null), "$[*].name");
    }

    @Test
    void createsAccountWithTodayAsDefaultDate() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, account("Nubank", "BANK", "2000.50"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader("Location")).endsWith(ACCOUNTS + "/" + id);
        assertThat((String) json(result, "$.name")).isEqualTo("Nubank");
        assertThat((String) json(result, "$.type")).isEqualTo("BANK");
        assertThat((String) json(result, "$.initialBalance")).isEqualTo("2000.50");
        assertThat((String) json(result, "$.balance")).isEqualTo("2000.50");
        assertThat((String) json(result, "$.initialBalanceDate")).isEqualTo(today().toString());
        assertThat((Boolean) json(result, "$.active")).isTrue();
        assertThat(names(s)).containsExactly("Nubank");
    }

    @Test
    void listsAccountsByNameIgnoringCase() {
        Session s = newSession("Ana");
        create(s, "banco", "0.00");
        create(s, "Alfa", "0.00");
        create(s, "Caixa", "0.00");

        assertThat(names(s)).containsExactly("Alfa", "banco", "Caixa");
    }

    @Test
    void acceptsNegativeInitialBalance() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, account("Cheque especial", "BANK", "-150.00"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.balance")).isEqualTo("-150.00");
    }

    static Stream<Arguments> invalidAccounts() {
        Map<String, Object> noType = account("Nubank", null, "10.00");
        return Stream.of(
                Arguments.of(account("   ", "BANK", "10.00"), "name"),
                Arguments.of(account("x".repeat(101), "BANK", "10.00"), "name"),
                Arguments.of(noType, "type"),
                Arguments.of(account("Nubank", "BANK", "10.555"), "initialBalance"),
                Arguments.of(account("Nubank", "BANK", "10000000000000.00"), "initialBalance"),
                Arguments.of(account("Nubank", "BANK", null), "initialBalance"));
    }

    @ParameterizedTest
    @MethodSource("invalidAccounts")
    void rejectsInvalidInput(Map<String, Object> body, String field) {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.errors." + field)).isNotBlank();
        assertThat(names(s)).isEmpty();
    }

    @Test
    void rejectsFutureInitialBalanceDate() {
        Session s = newSession("Ana");
        Map<String, Object> body = account("Nubank", "BANK", "10.00");
        body.put("initialBalanceDate", today().plusDays(1).toString());

        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.errors.initialBalanceDate"))
                .isEqualTo("A data do saldo não pode estar no futuro.");
        assertThat(names(s)).isEmpty();
    }

    @Test
    void rejectsDuplicateNameIgnoringCase() {
        Session a = newSession("Ana");
        Session b = newSession("Bruno");
        create(a, "Nubank", "0.00");

        MvcTestResult duplicate = send(a, HttpMethod.POST, ACCOUNTS, account(" nubank ", "WALLET", "0.00"));
        assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(duplicate, "$.title")).isEqualTo("Nome já usado");
        assertThat((String) json(duplicate, "$.errors.name")).isEqualTo("Já existe uma conta com esse nome.");

        create(b, "Nubank", "0.00");

        String other = create(a, "Inter", "0.00");
        MvcTestResult rename = send(a, HttpMethod.PUT, ACCOUNTS + "/" + other, account("NUBANK", "BANK", "0.00"));
        assertThat(rename).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(rename, "$.errors.name")).isEqualTo("Já existe uma conta com esse nome.");
    }

    @Test
    void updateAuditsOnlyInitialBalanceChanges() {
        Session s = newSession("Ana");
        String id = create(s, "Nubank", "2000.50");
        Map<String, Object> renamed = account("Nubank PJ", "BANK", "2000.50");
        renamed.put("initialBalanceDate", today().toString());

        MvcTestResult rename = send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, renamed);
        assertThat(rename).hasStatus(HttpStatus.OK);
        assertThat((String) json(rename, "$.name")).isEqualTo("Nubank PJ");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).isEmpty();

        Map<String, Object> rebalanced = account("Nubank PJ", "BANK", "10.00");
        rebalanced.put("initialBalanceDate", today().toString());
        MvcTestResult rebalance = send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, rebalanced);
        assertThat(rebalance).hasStatus(HttpStatus.OK);
        assertThat((String) json(rebalance, "$.balance")).isEqualTo("10.00");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("UPDATE_INITIAL_BALANCE");

        String before = auditField(s.tenantId(), UUID.fromString(id), "before", "initialBalance");
        String after = auditField(s.tenantId(), UUID.fromString(id), "after", "initialBalance");
        assertThat(before).isEqualTo("2000.50");
        assertThat(after).isEqualTo("10.00");
    }

    @Test
    void otherTenantsAccountIsNotFound() {
        Session a = newSession("Ana");
        Session b = newSession("Bruno");
        String foreign = ACCOUNTS + "/" + create(b, "Conta do Bruno", "0.00");

        for (MvcTestResult result : List.of(
                send(a, HttpMethod.GET, foreign, null),
                send(a, HttpMethod.PUT, foreign, account("Roubada", "BANK", "1.00")),
                send(a, HttpMethod.POST, foreign + "/archive", null),
                send(a, HttpMethod.POST, foreign + "/reactivate", null),
                send(a, HttpMethod.DELETE, foreign, null),
                send(a, HttpMethod.GET, ACCOUNTS + "/" + UUID.randomUUID(), null))) {
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
            assertThat((String) json(result, "$.title")).isEqualTo("Conta não encontrada");
        }

        MvcTestResult intact = send(b, HttpMethod.GET, foreign, null);
        assertThat((String) json(intact, "$.name")).isEqualTo("Conta do Bruno");
        assertThat((Boolean) json(intact, "$.active")).isTrue();
    }

    @Test
    void archiveRequiresZeroBalance() {
        Session s = newSession("Ana");
        for (String balance : List.of("10.00", "-0.01")) {
            String id = create(s, "Conta " + balance, balance);
            MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);
            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(result, "$.title")).isEqualTo("Saldo diferente de zero");
            assertThat((String) json(result, "$.detail")).isEqualTo("Só é possível arquivar uma conta com saldo zero.");
        }

        String zero = create(s, "Zerada", "0.00");
        MvcTestResult archived = send(s, HttpMethod.POST, ACCOUNTS + "/" + zero + "/archive", null);
        assertThat(archived).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(archived, "$.active")).isFalse();

        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + zero + "/archive", null)).hasStatus(HttpStatus.OK);
        assertThat(auditActions(s.tenantId(), UUID.fromString(zero))).containsExactly("ARCHIVE");
    }

    @Test
    void archivedAccountMustBeReactivatedBeforeEditing() {
        Session s = newSession("Ana");
        String id = create(s, "Carteira", "0.00");
        send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);

        MvcTestResult edit = send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, account("Carteira velha", "CASH", "0.00"));
        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Conta arquivada");
        assertThat((String) json(edit, "$.detail")).isEqualTo("Reative a conta para editá-la.");

        MvcTestResult reactivated = send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/reactivate", null);
        assertThat(reactivated).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(reactivated, "$.active")).isTrue();
        assertThat(send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, account("Carteira velha", "CASH", "0.00")))
                .hasStatus(HttpStatus.OK);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("ARCHIVE", "REACTIVATE");
    }

    @Test
    void deletesUnusedAccount() {
        Session s = newSession("Ana");
        String id = create(s, "Temporária", "50.00");

        assertThat(send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(send(s, HttpMethod.GET, ACCOUNTS + "/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("DELETE");
    }

    @Test
    void referencedAccountCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Usada", "0.00");

        try (ReferencingTable refs = ReferencingTable.create(env, "financial_accounts")) {
            refs.insert(s.tenantId(), UUID.fromString(id));

            MvcTestResult result = send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null);

            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(result, "$.title")).isEqualTo("Conta em uso");
            assertThat((String) json(result, "$.detail"))
                    .isEqualTo("Esta conta já tem lançamentos. Arquive-a em vez de excluir.");
            assertThat(send(s, HttpMethod.GET, ACCOUNTS + "/" + id, null)).hasStatus(HttpStatus.OK);
            assertThat(auditActions(s.tenantId(), UUID.fromString(id))).isEmpty();
        }
    }

    /**
     * Outra transação muda a linha e segura o lock; a requisição concorrente só pode decidir depois
     * que ela terminar. Espera até a requisição estar bloqueada num lock antes de liberar.
     */
    private MvcTestResult whileRowIsHeld(UUID tenant, String updateSql, UUID rowId, Callable<MvcTestResult> request)
            throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> holder = pool.submit(() -> TenantContextHolder.runInTenant(tenant, () ->
                    tx.executeWithoutResult(status -> {
                        jdbc.update(updateSql, rowId);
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

    @Test
    void reactivationWaitsForConcurrentChangeAndAuditsOnlyRealChanges() throws Exception {
        Session s = newSession("Ana");
        String id = create(s, "Carteira", "0.00");
        send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);

        // outra requisição já reativou a conta e ainda não terminou (clique duplo, outra aba)
        MvcTestResult result = whileRowIsHeld(s.tenantId(), "update financial_accounts set is_active = true where id = ?",
                UUID.fromString(id), () -> send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/reactivate", null));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(result, "$.active")).isTrue();
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("ARCHIVE");
    }
}
