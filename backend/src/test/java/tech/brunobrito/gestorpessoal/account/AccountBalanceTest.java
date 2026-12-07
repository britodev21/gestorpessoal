package tech.brunobrito.gestorpessoal.account;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Saldo atual = saldo inicial + efeito das movimentações não canceladas desde a data dele (RN-03). */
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

    private String account(Session s, String name, String initialBalance, LocalDate initialBalanceDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("type", "BANK");
        body.put("initialBalance", initialBalance);
        body.put("initialBalanceDate", initialBalanceDate == null ? null : initialBalanceDate.toString());
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String post(Session s, Map<String, Object> movement) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, movement);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String expense(Session s, String accountId, String amount) {
        return post(s, movement("EXPENSE", accountId, null, categoryIdByName(s.user(), s.tenant(), "Alimentação"), amount));
    }

    private String income(Session s, String accountId, String amount) {
        return post(s, movement("INCOME", accountId, null, categoryIdByName(s.user(), s.tenant(), "Salário"), amount));
    }

    private String balance(Session s, String accountId) {
        return json(send(s, HttpMethod.GET, ACCOUNTS + "/" + accountId, null), "$.balance");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    @Test
    void balanceAddsIncomeAndSubtractsExpense() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "100.00", null);
        income(s, nubank, "50.00");
        expense(s, nubank, "30.00");

        assertThat(balance(s, nubank)).isEqualTo("120.00");
        assertThat((String) json(send(s, HttpMethod.GET, ACCOUNTS, null), "$[0].balance")).isEqualTo("120.00");
    }

    @Test
    void transferMovesBetweenAccounts() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "100.00", null);
        String wallet = account(s, "Carteira", "0.00", null);

        post(s, movement("TRANSFER", nubank, wallet, null, "40.00"));

        assertThat(balance(s, nubank)).isEqualTo("60.00");
        assertThat(balance(s, wallet)).isEqualTo("40.00");
    }

    @Test
    void canceledDoesNotCount() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "100.00", null);
        String id = expense(s, nubank, "30.00");
        assertThat(balance(s, nubank)).isEqualTo("70.00");

        TenantContextHolder.runInTenant(s.tenantId(), () -> tx.executeWithoutResult(status -> jdbc.update(
                "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ?, "
                        + "cancel_reason = 'lançado errado' where id = ?", s.user().id(), UUID.fromString(id))));

        assertThat(balance(s, nubank)).isEqualTo("100.00");
    }

    @Test
    void initialBalanceDateIsTheBoundary() {
        Session s = newSession();
        LocalDate d = today().minusDays(5);
        String nubank = account(s, "Nubank", "100.00", d);
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");

        post(s, on(movement("EXPENSE", nubank, null, food, "10.00"), d));
        post(s, on(movement("EXPENSE", nubank, null, food, "20.00"), d.minusDays(1)));

        assertThat(balance(s, nubank)).isEqualTo("90.00");
    }

    @Test
    void archiveNeedsZeroComputedBalance() {
        Session s = newSession();
        String wallet = account(s, "Carteira", "0.00", null);
        income(s, wallet, "10.00");

        MvcTestResult refused = send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null);
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(refused, "$.title")).isEqualTo("Saldo diferente de zero");

        expense(s, wallet, "10.00");
        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null)).hasStatus(HttpStatus.OK);
    }
}
