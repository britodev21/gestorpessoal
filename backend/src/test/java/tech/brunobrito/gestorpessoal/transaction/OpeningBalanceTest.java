package tech.brunobrito.gestorpessoal.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Saldo inicial como movimentação (docs/architecture.md §10.3, ajuste; RN-03, RN-04, RN-70). */
class OpeningBalanceTest extends IntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";
    private static final String ACCOUNTS = "/api/v1/accounts";

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession() {
        RegisteredUser user = registerUser("Ana");
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String account(Session s, String name) {
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS,
                Map.of("name", name, "type", "BANK", "initialBalance", "0.00"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String post(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult cancel(Session s, String id) {
        return send(s, HttpMethod.POST, TRANSACTIONS + "/" + id + "/cancel", Map.of("reason", "valor errado"));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    @Test
    void createsOpeningWithFixedDescriptionAndAudit() {
        Session s = newSession();
        Map<String, Object> body = opening(account(s, "Nubank"), "-150.50");
        body.put("description", "qualquer coisa");
        body.put("notes", "extrato de dezembro");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, body);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.type")).isEqualTo("OPENING_BALANCE");
        assertThat((String) json(result, "$.amount")).isEqualTo("-150.50");
        assertThat((String) json(result, "$.description")).isEqualTo("Saldo inicial");
        assertThat((String) json(result, "$.notes")).isEqualTo("extrato de dezembro");
        assertThat((String) json(result, "$.date")).isEqualTo(today().toString());
        assertThat((Object) json(result, "$.categoryId")).isNull();
        assertThat((Object) json(result, "$.paymentMethod")).isNull();
        assertThat(auditActions(s.tenantId(), UUID.fromString(json(result, "$.id")))).containsExactly("CREATE");
    }

    @Test
    void openingRejectsCategoryDestinationAndPaymentMethod() {
        Session s = newSession();
        Map<String, Object> body = opening(account(s, "Nubank"), "10.00");
        body.put("categoryId", categoryIdByName(s.user(), s.tenant(), "Salário"));
        body.put("destinationAccountId", account(s, "Carteira"));
        body.put("paymentMethod", "PIX");

        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "categoryId")).isEqualTo("O saldo inicial não tem categoria.");
        assertThat(fieldError(result, "destinationAccountId")).isEqualTo("Só transferências têm conta de destino.");
        assertThat(fieldError(result, "paymentMethod")).isEqualTo("O saldo inicial não tem meio de pagamento.");
    }

    @Test
    void secondOpeningIsConflict() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String first = post(s, opening(nubank, "100.00"));

        MvcTestResult second = send(s, HttpMethod.POST, TRANSACTIONS, opening(nubank, "200.00"));

        assertThat(second).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(second, "$.title")).isEqualTo("Saldo inicial já informado");
        assertThat((String) json(second, "$.detail"))
                .isEqualTo("Esta conta já tem saldo inicial. Edite o que existe ou cancele-o antes de informar outro.");

        assertThat(cancel(s, first)).hasStatus(HttpStatus.OK);
        post(s, opening(nubank, "200.00"));
    }

    /** Dois saldos iniciais ao mesmo tempo: o segundo para no índice único e responde 409, não 500. */
    @Test
    void concurrentOpeningIsConflict() throws Exception {
        Session s = newSession();
        String nubank = account(s, "Nubank");

        MvcTestResult result = whileRowIsHeld(s.tenantId(),
                "insert into transactions (tenant_id, transaction_type, financial_account_id, amount, transaction_date, "
                        + "description, created_by) values (?, 'OPENING_BALANCE', ?, 50, current_date, 'Saldo inicial', ?)",
                new Object[] {s.tenantId(), UUID.fromString(nubank), s.user().id()},
                () -> send(s, HttpMethod.POST, TRANSACTIONS, opening(nubank, "100.00")));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Saldo inicial já informado");
    }

    @Test
    void openingKeepsTypeAndAccount() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        String id = post(s, opening(nubank, "100.00"));

        MvcTestResult toExpense = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("EXPENSE", nubank, null, food, "100.00"));
        assertThat(toExpense).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(toExpense, "type")).isEqualTo("O tipo do saldo inicial não muda.");

        MvcTestResult otherAccount = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                opening(account(s, "Carteira"), "100.00"));
        assertThat(otherAccount).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(otherAccount, "accountId")).isEqualTo("O saldo inicial não muda de conta.");

        String expense = post(s, movement("EXPENSE", nubank, null, food, "10.00"));
        MvcTestResult becomeOpening = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + expense, opening(nubank, "10.00"));
        assertThat(becomeOpening).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(becomeOpening, "type")).isEqualTo("Uma movimentação não vira saldo inicial.");

        MvcTestResult edited = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                on(opening(nubank, "80.00"), today().minusDays(2)));
        assertThat(edited).hasStatus(HttpStatus.OK);
        assertThat((String) json(edited, "$.amount")).isEqualTo("80.00");
        assertThat((String) json(edited, "$.date")).isEqualTo(today().minusDays(2).toString());
        assertThat((String) json(edited, "$.description")).isEqualTo("Saldo inicial");
    }

    /** Como as outras movimentações: mudar o saldo inicial mudaria o saldo de uma conta arquivada (RN-01). */
    @Test
    void openingOfArchivedAccountIsLocked() {
        Session s = newSession();
        String wallet = account(s, "Carteira");
        String id = post(s, opening(wallet, "0.00"));
        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null)).hasStatus(HttpStatus.OK);

        MvcTestResult edit = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, opening(wallet, "0.00"));
        MvcTestResult canceled = cancel(s, id);

        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Conta arquivada");
        assertThat(canceled).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(canceled, "$.title")).isEqualTo("Conta arquivada");
    }

    /** O saldo inicial não é receita nem despesa: fica fora dos totais, mas dá para filtrar por ele. */
    @Test
    void totalsAndFilterTreatOpeningApart() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        post(s, opening(nubank, "1000.00"));
        post(s, movement("EXPENSE", nubank, null, categoryIdByName(s.user(), s.tenant(), "Alimentação"), "30.00"));
        String month = "?from=" + today().withDayOfMonth(1) + "&to=" + today();

        MvcTestResult all = send(s, HttpMethod.GET, TRANSACTIONS + month, null);
        MvcTestResult openings = send(s, HttpMethod.GET, TRANSACTIONS + month + "&type=OPENING_BALANCE", null);

        assertThat((Integer) json(all, "$.totalItems")).isEqualTo(2);
        assertThat((String) json(all, "$.totals.income")).isEqualTo("0.00");
        assertThat((String) json(all, "$.totals.expense")).isEqualTo("30.00");
        assertThat((Integer) json(openings, "$.totalItems")).isEqualTo(1);
        assertThat((String) json(openings, "$.items[0].type")).isEqualTo("OPENING_BALANCE");
    }

    @Test
    void balanceCountsOpening() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        post(s, opening(nubank, "100.00"));

        assertThat((String) json(send(s, HttpMethod.GET, ACCOUNTS + "/" + nubank, null), "$.balance"))
                .isEqualTo("100.00");
    }

    /** Fora do saldo inicial, valor maior que zero e descrição continuam obrigatórios, e os erros vêm juntos. */
    @Test
    void otherTypesStillNeedPositiveAmountAndDescription() {
        Session s = newSession();
        Map<String, Object> body = movement("EXPENSE", account(s, "Nubank"), null,
                categoryIdByName(s.user(), s.tenant(), "Alimentação"), "0.00");
        body.remove("description");

        MvcTestResult zero = send(s, HttpMethod.POST, TRANSACTIONS, body);
        body.put("amount", "-5.00");
        MvcTestResult negative = send(s, HttpMethod.POST, TRANSACTIONS, body);

        assertThat(zero).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(zero, "amount")).isEqualTo("O valor deve ser maior que zero.");
        assertThat(fieldError(zero, "description")).isEqualTo("Informe a descrição.");
        assertThat(fieldError(negative, "amount")).isEqualTo("O valor deve ser maior que zero.");
    }
}
