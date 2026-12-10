package tech.brunobrito.gestorpessoal.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Números da visão geral (docs/architecture.md §10.7, RN-17, RN-40, RN-42). */
class DashboardApiTest extends DashboardScenarioTest {

    private static final String DASHBOARD = "/api/v1/dashboard";

    @BeforeEach
    void fixClock() {
        at("2027-01-15T15:00:00Z");
    }

    @Test
    void dashboardNumbers() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, DASHBOARD, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.month")).isEqualTo("2027-01");
        assertThat((String) json(result, "$.today")).isEqualTo("2027-01-15");
        assertThat((String) json(result, "$.balance")).isEqualTo("5720.00");
        assertThat((String) json(result, "$.openInvoices")).isEqualTo("300.00");
        assertThat((String) json(result, "$.income")).isEqualTo("5000.00");
        assertThat((String) json(result, "$.expense")).isEqualTo("580.00");
        assertThat((Integer) json(result, "$.overdue.payable.count")).isEqualTo(2);
        assertThat((String) json(result, "$.overdue.payable.amount")).isEqualTo("180.00");
        assertThat((Integer) json(result, "$.overdue.receivable.count")).isEqualTo(0);
        assertThat((String) json(result, "$.next7.payable")).isEqualTo("100.00");
        assertThat((String) json(result, "$.next7.receivable")).isEqualTo("0.00");
        assertThat((String) json(result, "$.next30.payable")).isEqualTo("400.00");
        assertThat((String) json(result, "$.next30.receivable")).isEqualTo("500.00");
        assertThat((String) json(result, "$.projectedDate")).isEqualTo("2027-01-31");
        assertThat((String) json(result, "$.projectedBalance")).isEqualTo("5440.00");
        assertThat((List<String>) json(result, "$.monthlyFlow[*].month"))
                .containsExactly("2026-08", "2026-09", "2026-10", "2026-11", "2026-12", "2027-01");
        assertThat((String) json(result, "$.monthlyFlow[5].income")).isEqualTo("5000.00");
        assertThat((String) json(result, "$.monthlyFlow[5].expense")).isEqualTo("580.00");
        assertThat((String) json(result, "$.monthlyFlow[4].expense")).isEqualTo("0.00");
        assertThat((List<String>) json(result, "$.upcoming[*].description"))
                .containsExactly("Aluguel atrasado", "Feira", "Internet", "Freela", "Fatura Nubank — fevereiro/2027");
    }

    @Test
    void expensesByCategorySplitsSettlements() {
        Scenario s = scenario("Ana");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        String housing = categoryIdByName(s.user(), s.tenant(), "Moradia");

        MvcTestResult result = send(s, HttpMethod.GET, DASHBOARD, null);

        assertThat((List<String>) json(result, "$.expensesByCategory[*].categoryId")).containsExactly(food, housing);
        assertThat((List<String>) json(result, "$.expensesByCategory[*].amount")).containsExactly("380.00", "200.00");
    }

    @Test
    void cardInvoiceCountsOnceEverywhere() {
        Scenario s = scenario("Ana");
        assertThat(send(s, HttpMethod.POST, "/api/v1/settlements",
                settlement(s.bank(), List.of(allocation(s.invoiceEntry(), "300"))))).hasStatus(HttpStatus.CREATED);

        MvcTestResult result = send(s, HttpMethod.GET, DASHBOARD, null);

        assertThat((String) json(result, "$.expense")).isEqualTo("580.00");
        assertThat((String) json(result, "$.openInvoices")).isEqualTo("0.00");
        assertThat((String) json(result, "$.balance")).isEqualTo("5420.00");
        assertThat((String) json(result, "$.next30.payable")).isEqualTo("100.00");
    }

    @Test
    void dashboardIsPerSpace() {
        scenario("Ana");
        RegisteredUser bia = registerUser("Bia");

        MvcTestResult result = call(HttpMethod.GET, DASHBOARD, bia, tenantOf(bia), null);

        assertThat((String) json(result, "$.balance")).isEqualTo("0.00");
        assertThat((String) json(result, "$.expense")).isEqualTo("0.00");
        assertThat((List<Object>) json(result, "$.upcoming")).isEmpty();
        assertThat((List<Object>) json(result, "$.expensesByCategory")).isEmpty();
    }
}
