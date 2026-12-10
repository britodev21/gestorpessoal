package tech.brunobrito.gestorpessoal.account;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import tech.brunobrito.gestorpessoal.support.Cards;
import tech.brunobrito.gestorpessoal.support.Entries;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;
import tech.brunobrito.gestorpessoal.support.ReferencingTable;

/** API de contas financeiras (docs/architecture.md §10.2 e o ajuste de §10.3; RN-01, RN-03, RN-62, RN-70). */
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

    private static Map<String, Object> account(String name, String type) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("type", type);
        return body;
    }

    /** Cria a conta e devolve o id. */
    private String create(Session s, String name) {
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, account(name, "BANK"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /** Informa o saldo inicial da conta (uma movimentação, RN-03) e devolve o id dele. */
    private String informOpening(Session s, String accountId, String amount, LocalDate date) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/transactions", on(opening(accountId, amount), date));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private List<String> names(Session s) {
        return json(send(s, HttpMethod.GET, ACCOUNTS, null), "$[*].name");
    }

    @Test
    void accountWithTransactionsCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Nubank");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        assertThat(send(s, HttpMethod.POST, "/api/v1/transactions", movement("EXPENSE", id, null, food, "10.00")))
                .hasStatus(HttpStatus.CREATED);

        MvcTestResult result = send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Conta em uso");
    }

    @Test
    void createsAccountWithNameAndTypeOnly() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, account("Nubank", "BANK"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader("Location")).endsWith(ACCOUNTS + "/" + id);
        assertThat((String) json(result, "$.name")).isEqualTo("Nubank");
        assertThat((String) json(result, "$.type")).isEqualTo("BANK");
        assertThat((String) json(result, "$.balance")).isEqualTo("0.00");
        assertThat((Object) json(result, "$.openingBalance")).isNull();
        assertThat((Boolean) json(result, "$.active")).isTrue();
        assertThat(body(result)).doesNotContain("initialBalance");
        assertThat(names(s)).containsExactly("Nubank");
    }

    /** O saldo inicial é uma movimentação; a conta mostra qual é, com valor e data (RN-03). */
    @Test
    void accountResponseShowsOpeningBalance() {
        Session s = newSession("Ana");
        String id = create(s, "Cheque especial");
        String openingId = informOpening(s, id, "-150.00", today().minusDays(3));

        MvcTestResult one = send(s, HttpMethod.GET, ACCOUNTS + "/" + id, null);
        MvcTestResult all = send(s, HttpMethod.GET, ACCOUNTS, null);

        assertThat((String) json(one, "$.openingBalance.transactionId")).isEqualTo(openingId);
        assertThat((String) json(one, "$.openingBalance.amount")).isEqualTo("-150.00");
        assertThat((String) json(one, "$.openingBalance.date")).isEqualTo(today().minusDays(3).toString());
        assertThat((String) json(one, "$.balance")).isEqualTo("-150.00");
        assertThat((String) json(all, "$[0].openingBalance.transactionId")).isEqualTo(openingId);
    }

    @Test
    void listsAccountsByNameIgnoringCase() {
        Session s = newSession("Ana");
        create(s, "banco");
        create(s, "Alfa");
        create(s, "Caixa");

        assertThat(names(s)).containsExactly("Alfa", "banco", "Caixa");
    }

    static Stream<Arguments> invalidAccounts() {
        return Stream.of(
                Arguments.of(account("   ", "BANK"), "name"),
                Arguments.of(account("x".repeat(101), "BANK"), "name"),
                Arguments.of(account("Nubank", null), "type"));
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
    void rejectsDuplicateNameIgnoringCase() {
        Session a = newSession("Ana");
        Session b = newSession("Bruno");
        create(a, "Nubank");

        MvcTestResult duplicate = send(a, HttpMethod.POST, ACCOUNTS, account(" nubank ", "WALLET"));
        assertThat(duplicate).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(duplicate, "$.title")).isEqualTo("Nome já usado");
        assertThat((String) json(duplicate, "$.errors.name")).isEqualTo("Já existe uma conta com esse nome.");

        create(b, "Nubank");

        String other = create(a, "Inter");
        MvcTestResult rename = send(a, HttpMethod.PUT, ACCOUNTS + "/" + other, account("NUBANK", "BANK"));
        assertThat(rename).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(rename, "$.errors.name")).isEqualTo("Já existe uma conta com esse nome.");
    }

    /** Nome e tipo mudam sem auditoria; só exclusão, arquivamento e reativação são auditados (RN-70). */
    @Test
    void updateChangesNameAndTypeWithoutAudit() {
        Session s = newSession("Ana");
        String id = create(s, "Nubank");

        MvcTestResult rename = send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, account("Nubank PJ", "WALLET"));

        assertThat(rename).hasStatus(HttpStatus.OK);
        assertThat((String) json(rename, "$.name")).isEqualTo("Nubank PJ");
        assertThat((String) json(rename, "$.type")).isEqualTo("WALLET");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).isEmpty();
    }

    @Test
    void otherTenantsAccountIsNotFound() {
        Session a = newSession("Ana");
        Session b = newSession("Bruno");
        String foreign = ACCOUNTS + "/" + create(b, "Conta do Bruno");

        for (MvcTestResult result : List.of(
                send(a, HttpMethod.GET, foreign, null),
                send(a, HttpMethod.PUT, foreign, account("Roubada", "BANK")),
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
            String id = create(s, "Conta " + balance);
            informOpening(s, id, balance, today());
            MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);
            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(result, "$.title")).isEqualTo("Saldo diferente de zero");
            assertThat((String) json(result, "$.detail")).isEqualTo("Só é possível arquivar uma conta com saldo zero.");
        }

        String zero = create(s, "Zerada");
        MvcTestResult archived = send(s, HttpMethod.POST, ACCOUNTS + "/" + zero + "/archive", null);
        assertThat(archived).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(archived, "$.active")).isFalse();

        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + zero + "/archive", null)).hasStatus(HttpStatus.OK);
        assertThat(auditActions(s.tenantId(), UUID.fromString(zero))).containsExactly("ARCHIVE");
    }

    @Test
    void archivedAccountMustBeReactivatedBeforeEditing() {
        Session s = newSession("Ana");
        String id = create(s, "Carteira");
        send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);

        MvcTestResult edit = send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, account("Carteira velha", "CASH"));
        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Conta arquivada");
        assertThat((String) json(edit, "$.detail")).isEqualTo("Reative a conta para editá-la.");

        MvcTestResult reactivated = send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/reactivate", null);
        assertThat(reactivated).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(reactivated, "$.active")).isTrue();
        assertThat(send(s, HttpMethod.PUT, ACCOUNTS + "/" + id, account("Carteira velha", "CASH")))
                .hasStatus(HttpStatus.OK);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("ARCHIVE", "REACTIVATE");
    }

    @Test
    void deletesUnusedAccount() {
        Session s = newSession("Ana");
        String id = create(s, "Temporária");

        assertThat(send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(send(s, HttpMethod.GET, ACCOUNTS + "/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("DELETE");
    }

    /** O saldo inicial é uma movimentação, e movimentações nunca são apagadas: só arquivar (RN-01, RN-08). */
    @Test
    void accountWithOpeningBalanceCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Criada por engano");
        String openingId = informOpening(s, id, "10.00", today());
        assertThat(send(s, HttpMethod.POST, "/api/v1/transactions/" + openingId + "/cancel",
                Map.of("reason", "conta errada"))).hasStatus(HttpStatus.OK);

        MvcTestResult result = send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Conta em uso");
        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null)).hasStatus(HttpStatus.OK);
    }

    /** A conta prevista de um lançamento também a referencia (RN-01, docs/architecture.md §10.4). */
    @Test
    void accountUsedByAnEntryCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Nubank");
        Map<String, Object> entry = Entries.entry("OUT", "Aluguel", "10.00", today(),
                categoryIdByName(s.user(), s.tenant(), "Moradia"));
        entry.put("accountId", id);
        assertThat(send(s, HttpMethod.POST, "/api/v1/scheduled-entries", entry)).hasStatus(HttpStatus.CREATED);

        MvcTestResult result = send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Conta em uso");
    }

    /** Uma regra conta como uso mesmo antes de gerar lançamento (início depois do horizonte, §10.5). */
    @Test
    void accountUsedByARuleCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Nubank");
        Map<String, Object> rule = Entries.recurrence("OUT", "Seguro", "90.00",
                categoryIdByName(s.user(), s.tenant(), "Moradia"), "YEARLY", 1, today().plusYears(1));
        rule.put("accountId", id);
        assertThat(send(s, HttpMethod.POST, "/api/v1/recurrences", rule)).hasStatus(HttpStatus.CREATED);

        MvcTestResult result = send(s, HttpMethod.DELETE, ACCOUNTS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Conta em uso");
    }

    @Test
    void referencedAccountCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Usada");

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

    @Test
    void reactivationWaitsForConcurrentChangeAndAuditsOnlyRealChanges() throws Exception {
        Session s = newSession("Ana");
        String id = create(s, "Carteira");
        send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/archive", null);

        // outra requisição já reativou a conta e ainda não terminou (clique duplo, outra aba)
        MvcTestResult result = whileRowIsHeld(s.tenantId(), "update financial_accounts set is_active = true where id = ?",
                UUID.fromString(id), () -> send(s, HttpMethod.POST, ACCOUNTS + "/" + id + "/reactivate", null));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(result, "$.active")).isTrue();
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("ARCHIVE");
    }

    /** Conta de um cartão novo (docs/architecture.md §10.6). */
    private String cardAccount(Session s) {
        MvcTestResult result = send(s, HttpMethod.POST, Cards.CARDS, Cards.nubank());
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.accountId");
    }

    /** O cartão é cadastrado e editado pela página dele; uma conta não vira cartão (RN-90). */
    @Test
    void creditCardTypeIsRefusedOnAccounts() {
        Session s = newSession("Ana");

        MvcTestResult created = send(s, HttpMethod.POST, ACCOUNTS, account("Inter", "CREDIT_CARD"));
        assertThat(created).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(created, "$.errors.type")).isEqualTo("Para cadastrar um cartão, use \"Novo cartão\".");

        String card = cardAccount(s);
        MvcTestResult editCard = send(s, HttpMethod.PUT, ACCOUNTS + "/" + card, account("Roxinho", "CREDIT_CARD"));
        assertThat(editCard).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(editCard, "$.title")).isEqualTo("Conta de cartão");
        assertThat((String) json(editCard, "$.detail")).isEqualTo("Edite o cartão pela página dele.");

        String bank = create(s, "Banco");
        MvcTestResult toCard = send(s, HttpMethod.PUT, ACCOUNTS + "/" + bank, account("Banco", "CREDIT_CARD"));
        assertThat(toCard).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(toCard, "$.errors.type")).isEqualTo("Uma conta não vira cartão.");
    }

    @Test
    void cardAccountArchivesWithZeroBalance() {
        Session s = newSession("Ana");
        String card = cardAccount(s);

        MvcTestResult archived = send(s, HttpMethod.POST, ACCOUNTS + "/" + card + "/archive", null);
        assertThat(archived).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(archived, "$.active")).isFalse();
        MvcTestResult reactivated = send(s, HttpMethod.POST, ACCOUNTS + "/" + card + "/reactivate", null);
        assertThat((Boolean) json(reactivated, "$.active")).isTrue();
    }
}
