package tech.brunobrito.gestorpessoal.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** O Resumo por mês, semana e dia (docs/architecture.md §10.21, RN-17, RN-80, RN-110). */
class SummaryApiTest extends DashboardScenarioTest {

    private static final String SUMMARY = "/api/v1/summary";

    @BeforeEach
    void fixClock() {
        at("2027-01-15T15:00:00Z");
    }

    @Test
    void monthSummary() {
        Scenario s = scenario("Ana");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        String housing = categoryIdByName(s.user(), s.tenant(), "Moradia");

        MvcTestResult result = send(s, HttpMethod.GET, SUMMARY, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.period")).isEqualTo("MONTH");
        assertThat((String) json(result, "$.from")).isEqualTo("2027-01-01");
        assertThat((String) json(result, "$.to")).isEqualTo("2027-01-31");
        assertThat((String) json(result, "$.today")).isEqualTo("2027-01-15");
        assertThat((String) json(result, "$.income")).isEqualTo("5000.00");
        assertThat((String) json(result, "$.expense")).isEqualTo("580.00");
        assertThat((String) json(result, "$.result")).isEqualTo("4420.00");
        assertThat((String) json(result, "$.previous.from")).isEqualTo("2026-12-01");
        assertThat((String) json(result, "$.previous.to")).isEqualTo("2026-12-31");
        assertThat((String) json(result, "$.previous.income")).isEqualTo("0.00");
        assertThat((String) json(result, "$.previous.expense")).isEqualTo("0.00");
        assertThat((List<String>) json(result, "$.days[*].date")).hasSize(31).startsWith("2027-01-01")
                .endsWith("2027-01-31");
        assertThat((String) json(result, "$.days[4].income")).isEqualTo("5000.00");
        assertThat((String) json(result, "$.days[5].expense")).isEqualTo("200.00");
        // A quitação da Feira entra pelo dinheiro pago: 70 + 15 de juros − 5 de desconto.
        assertThat((String) json(result, "$.days[11].expense")).isEqualTo("80.00");
        assertThat((String) json(result, "$.days[13].expense")).isEqualTo("0.00");
        assertThat((String) json(result, "$.days[14].expense")).isEqualTo("300.00");
        assertThat((List<String>) json(result, "$.categories[*].categoryId")).containsExactly(food, housing);
        assertThat((List<String>) json(result, "$.categories[*].amount")).containsExactly("380.00", "200.00");
    }

    @Test
    void weekSummary() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, SUMMARY + "?period=WEEK&date=2027-01-15", null);

        assertThat((String) json(result, "$.period")).isEqualTo("WEEK");
        assertThat((String) json(result, "$.from")).isEqualTo("2027-01-11");
        assertThat((String) json(result, "$.to")).isEqualTo("2027-01-17");
        assertThat((String) json(result, "$.income")).isEqualTo("0.00");
        assertThat((String) json(result, "$.expense")).isEqualTo("380.00");
        assertThat((List<String>) json(result, "$.days[*].date")).hasSize(7);
        assertThat((String) json(result, "$.previous.from")).isEqualTo("2027-01-04");
        assertThat((String) json(result, "$.previous.to")).isEqualTo("2027-01-10");
        assertThat((String) json(result, "$.previous.income")).isEqualTo("5000.00");
        assertThat((String) json(result, "$.previous.expense")).isEqualTo("200.00");
    }

    /** A semana vai de segunda a domingo, mesmo atravessando a virada do ano (decisão 156). */
    @Test
    void weekAcrossYears() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, SUMMARY + "?period=WEEK&date=2027-01-01", null);

        assertThat((String) json(result, "$.from")).isEqualTo("2026-12-28");
        assertThat((String) json(result, "$.to")).isEqualTo("2027-01-03");
    }

    @Test
    void daySummaryDefaultsToTheSpaceToday() {
        Scenario s = scenario("Ana");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");

        MvcTestResult result = send(s, HttpMethod.GET, SUMMARY + "?period=DAY", null);

        assertThat((String) json(result, "$.from")).isEqualTo("2027-01-15");
        assertThat((String) json(result, "$.to")).isEqualTo("2027-01-15");
        assertThat((String) json(result, "$.expense")).isEqualTo("300.00");
        assertThat((List<String>) json(result, "$.days[*].date")).containsExactly("2027-01-15");
        assertThat((List<String>) json(result, "$.categories[*].categoryId")).containsExactly(food);
        assertThat((String) json(result, "$.previous.from")).isEqualTo("2027-01-14");
        assertThat((String) json(result, "$.previous.expense")).isEqualTo("0.00");
    }

    @Test
    void invalidPeriodAndDate() {
        Scenario s = scenario("Ana");

        MvcTestResult period = send(s, HttpMethod.GET, SUMMARY + "?period=YEAR", null);
        MvcTestResult date = send(s, HttpMethod.GET, SUMMARY + "?date=2027-02-30", null);

        assertThat(period).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(period, "$.errors.period")).isEqualTo("Use DAY, WEEK ou MONTH.");
        assertThat(date).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(date, "$.errors.date")).isEqualTo("Use o formato aaaa-mm-dd.");
    }

    @Test
    void summaryIsPerSpace() {
        scenario("Ana");
        RegisteredUser bia = registerUser("Bia");

        MvcTestResult result = call(HttpMethod.GET, SUMMARY, bia, tenantOf(bia), null);

        assertThat((String) json(result, "$.income")).isEqualTo("0.00");
        assertThat((String) json(result, "$.expense")).isEqualTo("0.00");
        assertThat((List<Object>) json(result, "$.categories")).isEmpty();
    }
}
