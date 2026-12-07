package tech.brunobrito.gestorpessoal.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Criar e consultar movimentações (docs/architecture.md §10.3, RN-04 a RN-07, RN-62, RN-70). */
class TransactionApiTest extends IntegrationTest {

    static final String TRANSACTIONS = "/api/v1/transactions";

    /** Usuário com o espaço financeiro pessoal. */
    record Session(RegisteredUser user, String tenant) {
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

    /** Cria uma conta bancária com saldo inicial zero e devolve o id. */
    private String account(Session s, String name) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/accounts",
                Map.of("name", name, "type", "BANK", "initialBalance", "0.00"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /** Id de uma categoria padrão do espaço (RN-60), pelo nome. */
    private String category(Session s, String name) {
        return categoryIdByName(s.user(), s.tenant(), name);
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    @Test
    void createsExpenseWithTodayAsDefaultDate() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, food, "230"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(TRANSACTIONS + "/" + id);
        assertThat((String) json(result, "$.type")).isEqualTo("EXPENSE");
        assertThat((String) json(result, "$.status")).isEqualTo("POSTED");
        assertThat((String) json(result, "$.amount")).isEqualTo("230.00");
        assertThat((String) json(result, "$.date")).isEqualTo(today().toString());
        assertThat((String) json(result, "$.accountId")).isEqualTo(nubank);
        assertThat((String) json(result, "$.categoryId")).isEqualTo(food);
        assertThat((Object) json(result, "$.destinationAccountId")).isNull();
        assertThat((Object) json(result, "$.canceledAt")).isNull();
    }

    @Test
    void createsTransferBetweenTwoAccounts() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String wallet = account(s, "Carteira");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", nubank, wallet, null, "200.00"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.destinationAccountId")).isEqualTo(wallet);
        assertThat((Object) json(result, "$.categoryId")).isNull();
    }

    @Test
    void createAuditsWithUser() {
        Session s = newSession("Ana");
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS,
                movement("INCOME", account(s, "Nubank"), null, category(s, "Salário"), "5000.00"));
        UUID id = UUID.fromString(json(result, "$.id"));

        assertThat(auditActions(s.tenantId(), id)).containsExactly("CREATE");
        Map<String, Object> audit = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status ->
                jdbc.queryForMap("select user_id, entity_type, changes -> 'after' ->> 'amount' as amount "
                        + "from audit_logs where entity_id = ?", id)));
        assertThat(audit.get("user_id")).isEqualTo(s.user().id());
        assertThat(audit.get("entity_type")).isEqualTo("TRANSACTION");
        assertThat(audit.get("amount")).isEqualTo("5000.00");
    }

    @Test
    void rejectsMissingFields() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, Map.of());

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "type")).isEqualTo("Escolha o tipo da movimentação.");
        assertThat(fieldError(result, "accountId")).isEqualTo("Escolha a conta.");
        assertThat(fieldError(result, "amount")).isEqualTo("Informe o valor.");
        assertThat(fieldError(result, "description")).isEqualTo("Informe a descrição.");
    }

    @Test
    void rejectsCategoryOfOtherType() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS,
                movement("EXPENSE", account(s, "Nubank"), null, category(s, "Salário"), "10.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "categoryId")).isEqualTo("Escolha uma categoria de despesa.");
    }

    @Test
    void rejectsArchivedAccountAndCategory() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");
        assertThat(send(s, HttpMethod.POST, "/api/v1/accounts/" + nubank + "/archive", null)).hasStatus(HttpStatus.OK);
        assertThat(send(s, HttpMethod.POST, "/api/v1/categories/" + food + "/archive", null)).hasStatus(HttpStatus.OK);

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, food, "10.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "accountId")).isEqualTo("Esta conta está arquivada.");
        assertThat(fieldError(result, "categoryId")).isEqualTo("Esta categoria está arquivada.");
    }

    @Test
    void rejectsAccountAndCategoryOfAnotherTenant() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");

        MvcTestResult result = send(ana, HttpMethod.POST, TRANSACTIONS,
                movement("EXPENSE", account(bia, "Nubank"), null, category(bia, "Alimentação"), "10.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "accountId")).isEqualTo("Conta não encontrada.");
        assertThat(fieldError(result, "categoryId")).isEqualTo("Categoria não encontrada.");
    }

    @Test
    void rejectsTransferShapeErrors() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String wallet = account(s, "Carteira");
        String food = category(s, "Alimentação");

        MvcTestResult noDestination = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", nubank, null, null, "10"));
        assertThat(fieldError(noDestination, "destinationAccountId")).isEqualTo("Escolha a conta de destino.");

        MvcTestResult sameAccount = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", nubank, nubank, null, "10"));
        assertThat(fieldError(sameAccount, "destinationAccountId")).isEqualTo("Escolha uma conta diferente da de origem.");

        MvcTestResult withCategory = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", nubank, wallet, food, "10"));
        assertThat(fieldError(withCategory, "categoryId")).isEqualTo("Transferências não têm categoria.");

        MvcTestResult expenseWithDestination = send(s, HttpMethod.POST, TRANSACTIONS,
                movement("EXPENSE", nubank, wallet, food, "10"));
        assertThat(fieldError(expenseWithDestination, "destinationAccountId"))
                .isEqualTo("Só transferências têm conta de destino.");

        MvcTestResult expenseWithoutCategory = send(s, HttpMethod.POST, TRANSACTIONS,
                movement("EXPENSE", nubank, null, null, "10"));
        assertThat(fieldError(expenseWithoutCategory, "categoryId")).isEqualTo("Escolha a categoria.");

        for (MvcTestResult result : List.of(noDestination, sameAccount, withCategory, expenseWithDestination,
                expenseWithoutCategory)) {
            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        }
    }

    @Test
    void rejectsZeroAndNegativeAmounts() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");

        for (String amount : List.of("0", "0.00", "-5")) {
            MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, food, amount));
            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(fieldError(result, "amount")).isEqualTo("O valor deve ser maior que zero.");
        }
    }

    @Test
    void acceptsLocalTodayAndRejectsTomorrowAtNight() {
        // 23:30 de 07/12 em Campo Grande; em UTC já é 08/12
        clock.set(Instant.parse("2026-12-08T03:30:00Z"));
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");

        Map<String, Object> today = movement("EXPENSE", nubank, null, food, "10.00");
        today.put("date", "2026-12-07");
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, today)).hasStatus(HttpStatus.CREATED);

        Map<String, Object> tomorrow = movement("EXPENSE", nubank, null, food, "10.00");
        tomorrow.put("date", "2026-12-08");
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, tomorrow);
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "date")).isEqualTo("A data não pode estar no futuro.");
    }

    @Test
    void getReturnsTransaction() {
        Session s = newSession("Ana");
        Map<String, Object> body = movement("EXPENSE", account(s, "Nubank"), null, category(s, "Alimentação"), "45.90");
        body.put("description", "  Padaria  ");
        body.put("paymentMethod", "PIX");
        body.put("notes", "pão e café");
        String id = json(send(s, HttpMethod.POST, TRANSACTIONS, body), "$.id");

        MvcTestResult result = send(s, HttpMethod.GET, TRANSACTIONS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.description")).isEqualTo("Padaria");
        assertThat((String) json(result, "$.paymentMethod")).isEqualTo("PIX");
        assertThat((String) json(result, "$.notes")).isEqualTo("pão e café");
        assertThat((String) json(result, "$.amount")).isEqualTo("45.90");
    }

    @Test
    void otherTenantGets404() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");
        String id = json(send(ana, HttpMethod.POST, TRANSACTIONS,
                movement("EXPENSE", account(ana, "Nubank"), null, category(ana, "Alimentação"), "10.00")), "$.id");

        MvcTestResult result = send(bia, HttpMethod.GET, TRANSACTIONS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat((String) json(result, "$.title")).isEqualTo("Movimentação não encontrada");
    }

    @Test
    void createWaitsForConcurrentCategoryChange() throws Exception {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");

        // outra requisição está mudando o tipo da categoria e ainda não terminou (RN-02, RN-06)
        MvcTestResult result = whileRowIsHeld(s.tenantId(), "update categories set category_type = 'INCOME' where id = ?",
                UUID.fromString(food),
                () -> send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, food, "10.00")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "categoryId")).isEqualTo("Escolha uma categoria de despesa.");
    }

    @Test
    void createWaitsForConcurrentArchive() throws Exception {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        String food = category(s, "Alimentação");

        // outra requisição está arquivando a conta e ainda não terminou
        MvcTestResult result = whileRowIsHeld(s.tenantId(), "update financial_accounts set is_active = false where id = ?",
                UUID.fromString(nubank),
                () -> send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, food, "10.00")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "accountId")).isEqualTo("Esta conta está arquivada.");
    }
}
