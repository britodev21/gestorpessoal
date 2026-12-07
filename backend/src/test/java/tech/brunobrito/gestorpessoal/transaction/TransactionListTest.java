package tech.brunobrito.gestorpessoal.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Lista de movimentações: filtros, ordem, páginas e totais (docs/architecture.md §10.3). */
class TransactionListTest extends IntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";

    private record Session(RegisteredUser user, String tenant, String nubank, String wallet, String food,
                           String salary) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        String nubank = json(call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Nubank", "type", "BANK", "initialBalance", "0.00")), "$.id");
        String wallet = json(call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Carteira", "type", "CASH", "initialBalance", "0.00")), "$.id");
        return new Session(user, tenant, nubank, wallet, categoryIdByName(user, tenant, "Alimentação"),
                categoryIdByName(user, tenant, "Salário"));
    }

    private MvcTestResult list(Session s, String query) {
        MvcTestResult result = call(HttpMethod.GET, TRANSACTIONS + query, s.user(), s.tenant(), null);
        assertThat(result).hasStatus(HttpStatus.OK);
        return result;
    }

    private String post(Session s, Map<String, Object> body) {
        MvcTestResult result = call(HttpMethod.POST, TRANSACTIONS, s.user(), s.tenant(), body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String expense(Session s, String amount, LocalDate date) {
        return post(s, on(movement("EXPENSE", s.nubank(), null, s.food(), amount), date));
    }

    private void cancelBySql(Session s, String id) {
        TenantContextHolder.runInTenant(s.tenantId(), () -> tx.executeWithoutResult(status -> jdbc.update(
                "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ?, "
                        + "cancel_reason = 'teste' where id = ?", s.user().id(), UUID.fromString(id))));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    @Test
    void listsNewestFirstAndHidesCanceledByDefault() {
        Session s = newSession("Ana");
        String old = expense(s, "1.00", today().minusDays(2));
        String canceled = expense(s, "2.00", today().minusDays(1));
        String newest = expense(s, "3.00", today());
        cancelBySql(s, canceled);

        List<String> ids = json(list(s, ""), "$.items[*].id");
        assertThat(ids).containsExactly(newest, old);

        List<String> all = json(list(s, "?includeCanceled=true"), "$.items[*].id");
        assertThat(all).containsExactly(newest, canceled, old);
        assertThat((String) json(list(s, "?includeCanceled=true"), "$.items[1].status")).isEqualTo("CANCELED");
    }

    @Test
    void sameDayKeepsLastCreatedFirst() {
        Session s = newSession("Ana");
        String first = expense(s, "1.00", today());
        String second = expense(s, "2.00", today());

        List<String> ids = json(list(s, ""), "$.items[*].id");
        assertThat(ids).containsExactly(second, first);
    }

    @Test
    void filtersByPeriodTypeAndCategory() {
        Session s = newSession("Ana");
        String transport = categoryIdByName(s.user(), s.tenant(), "Transporte");
        String oldFood = expense(s, "1.00", today().minusDays(10));
        String food = expense(s, "2.00", today().minusDays(3));
        post(s, on(movement("INCOME", s.nubank(), null, s.salary(), "3.00"), today().minusDays(3)));
        post(s, on(movement("EXPENSE", s.nubank(), null, transport, "4.00"), today().minusDays(3)));

        List<String> filtered = json(list(s, "?from=" + today().minusDays(5) + "&to=" + today()
                + "&type=EXPENSE&categoryId=" + s.food()), "$.items[*].id");
        assertThat(filtered).containsExactly(food);

        LocalDate day = today().minusDays(10);
        List<String> oneDay = json(list(s, "?from=" + day + "&to=" + day), "$.items[*].id");
        assertThat(oneDay).containsExactly(oldFood);

        List<String> incomes = json(list(s, "?type=INCOME"), "$.items[*].type");
        assertThat(incomes).containsExactly("INCOME");
    }

    @Test
    void accountFilterIncludesIncomingTransfers() {
        Session s = newSession("Ana");
        String transfer = post(s, movement("TRANSFER", s.nubank(), s.wallet(), null, "40.00"));
        expense(s, "1.00", today());

        List<String> wallet = json(list(s, "?accountId=" + s.wallet()), "$.items[*].id");
        assertThat(wallet).containsExactly(transfer);

        List<String> nubank = json(list(s, "?accountId=" + s.nubank()), "$.items[*].id");
        assertThat(nubank).hasSize(2);
    }

    @Test
    void totalsIgnoreTransfersAndCanceled() {
        Session s = newSession("Ana");
        post(s, movement("INCOME", s.nubank(), null, s.salary(), "100.00"));
        expense(s, "30.00", today());
        post(s, movement("TRANSFER", s.nubank(), s.wallet(), null, "40.00"));
        cancelBySql(s, expense(s, "99.00", today()));

        for (String query : List.of("", "?includeCanceled=true")) {
            MvcTestResult result = list(s, query);
            assertThat((String) json(result, "$.totals.income")).isEqualTo("100.00");
            assertThat((String) json(result, "$.totals.expense")).isEqualTo("30.00");
        }
    }

    @Test
    void paginatesWithTotalsOverAllPages() {
        Session s = newSession("Ana");
        TenantContextHolder.runInTenant(s.tenantId(), () -> tx.executeWithoutResult(status -> {
            for (int i = 0; i < 51; i++) {
                jdbc.update("insert into transactions (tenant_id, transaction_type, financial_account_id, category_id, "
                                + "amount, transaction_date, description, created_by) "
                                + "values (?, 'EXPENSE', ?, ?, 1.00, current_date, 'Café', ?)",
                        s.tenantId(), UUID.fromString(s.nubank()), UUID.fromString(s.food()), s.user().id());
            }
        }));

        MvcTestResult first = list(s, "?size=50");
        assertThat((List<?>) json(first, "$.items")).hasSize(50);
        assertThat((Integer) json(first, "$.page")).isZero();
        assertThat((Integer) json(first, "$.size")).isEqualTo(50);
        assertThat((Integer) json(first, "$.totalPages")).isEqualTo(2);
        assertThat(((Number) json(first, "$.totalItems")).longValue()).isEqualTo(51L);
        assertThat((String) json(first, "$.totals.expense")).isEqualTo("51.00");

        MvcTestResult second = list(s, "?page=1&size=50");
        assertThat((List<?>) json(second, "$.items")).hasSize(1);
        assertThat((String) json(second, "$.totals.expense")).isEqualTo("51.00");

        assertThat((Integer) json(list(s, ""), "$.size")).isEqualTo(50);
        assertThat((Integer) json(list(s, "?size=500"), "$.size")).isEqualTo(100);
    }

    @Test
    void otherTenantSeesNothing() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");
        expense(ana, "10.00", today());

        MvcTestResult result = list(bia, "");

        assertThat((List<?>) json(result, "$.items")).isEmpty();
        assertThat(((Number) json(result, "$.totalItems")).longValue()).isZero();
        assertThat((String) json(result, "$.totals.expense")).isEqualTo("0.00");
    }
}
