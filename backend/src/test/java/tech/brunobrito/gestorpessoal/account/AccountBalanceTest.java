package tech.brunobrito.gestorpessoal.account;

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

/**
 * Saldo atual = soma dos efeitos das movimentações não canceladas da conta com data igual ou posterior à
 * do saldo inicial, que também é uma movimentação; sem saldo inicial, todas contam (RN-03).
 */
class AccountBalanceTest extends IntegrationTest {

    private static final String ACCOUNTS = "/api/v1/accounts";
    private static final String TRANSACTIONS = "/api/v1/transactions";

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
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, Map.of("name", name, "type", "BANK"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String post(Session s, Map<String, Object> movement) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String openingOn(Session s, String accountId, String amount, LocalDate date) {
        return post(s, on(opening(accountId, amount), date));
    }

    private Map<String, Object> expenseBody(Session s, String accountId, String amount) {
        return movement("EXPENSE", accountId, null, categoryIdByName(s.user(), s.tenant(), "Alimentação"), amount);
    }

    private String expense(Session s, String accountId, String amount) {
        return post(s, expenseBody(s, accountId, amount));
    }

    private String income(Session s, String accountId, String amount) {
        return post(s, movement("INCOME", accountId, null, categoryIdByName(s.user(), s.tenant(), "Salário"), amount));
    }

    private void cancel(Session s, String id) {
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS + "/" + id + "/cancel", Map.of("reason", "lançado errado")))
                .hasStatus(HttpStatus.OK);
    }

    private String balance(Session s, String accountId) {
        return json(send(s, HttpMethod.GET, ACCOUNTS + "/" + accountId, null), "$.balance");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    @Test
    void balanceStartsAtOpening() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        openingOn(s, nubank, "100.00", today());
        income(s, nubank, "50.00");
        expense(s, nubank, "30.00");

        assertThat(balance(s, nubank)).isEqualTo("120.00");
        assertThat((String) json(send(s, HttpMethod.GET, ACCOUNTS, null), "$[0].balance")).isEqualTo("120.00");
    }

    @Test
    void withoutOpeningEveryMovementCounts() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        post(s, on(expenseBody(s, nubank, "20.00"), today().minusDays(10)));

        assertThat(balance(s, nubank)).isEqualTo("-20.00");
    }

    @Test
    void openingDateIsTheBoundary() {
        Session s = newSession();
        LocalDate d = today().minusDays(5);
        String nubank = account(s, "Nubank");
        String openingId = openingOn(s, nubank, "100.00", d);
        post(s, on(expenseBody(s, nubank, "10.00"), d));
        post(s, on(expenseBody(s, nubank, "20.00"), d.minusDays(1)));

        assertThat(balance(s, nubank)).isEqualTo("90.00");

        assertThat(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + openingId, on(opening(nubank, "100.00"), d.minusDays(1))))
                .hasStatus(HttpStatus.OK);
        assertThat(balance(s, nubank)).isEqualTo("70.00");
    }

    /** Sem saldo inicial não cancelado, não há corte; outro saldo inicial passa a ser o corte. */
    @Test
    void canceledOpeningLeavesNoBoundary() {
        Session s = newSession();
        LocalDate d = today().minusDays(5);
        String nubank = account(s, "Nubank");
        String openingId = openingOn(s, nubank, "100.00", d);
        post(s, on(expenseBody(s, nubank, "10.00"), d));
        post(s, on(expenseBody(s, nubank, "20.00"), d.minusDays(1)));

        cancel(s, openingId);
        assertThat(balance(s, nubank)).isEqualTo("-30.00");

        openingOn(s, nubank, "50.00", d);
        assertThat(balance(s, nubank)).isEqualTo("40.00");
    }

    /** Cada conta usa o próprio corte: antes do corte do destino, a transferência só conta na origem. */
    @Test
    void transferUsesEachAccountsOwnBoundary() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String wallet = account(s, "Carteira");
        openingOn(s, nubank, "100.00", today().minusDays(5));
        openingOn(s, wallet, "10.00", today());

        post(s, on(movement("TRANSFER", nubank, wallet, null, "40.00"), today().minusDays(2)));

        assertThat(balance(s, nubank)).isEqualTo("60.00");
        assertThat(balance(s, wallet)).isEqualTo("10.00");
    }

    @Test
    void transferMovesBetweenAccounts() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String wallet = account(s, "Carteira");
        openingOn(s, nubank, "100.00", today());

        post(s, movement("TRANSFER", nubank, wallet, null, "40.00"));

        assertThat(balance(s, nubank)).isEqualTo("60.00");
        assertThat(balance(s, wallet)).isEqualTo("40.00");
    }

    @Test
    void canceledDoesNotCount() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        openingOn(s, nubank, "100.00", today());
        String id = expense(s, nubank, "30.00");
        assertThat(balance(s, nubank)).isEqualTo("70.00");

        cancel(s, id);

        assertThat(balance(s, nubank)).isEqualTo("100.00");
    }

    @Test
    void archiveNeedsZeroComputedBalance() {
        Session s = newSession();
        String wallet = account(s, "Carteira");
        income(s, wallet, "10.00");

        MvcTestResult refused = send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null);
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(refused, "$.title")).isEqualTo("Saldo diferente de zero");

        expense(s, wallet, "10.00");
        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null)).hasStatus(HttpStatus.OK);
    }
}
