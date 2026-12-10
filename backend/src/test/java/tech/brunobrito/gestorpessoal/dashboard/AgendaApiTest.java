package tech.brunobrito.gestorpessoal.dashboard;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Agenda do mês e saldo previsto por dia (docs/architecture.md §10.7, RN-41, RN-42). */
class AgendaApiTest extends DashboardScenarioTest {

    private static final String AGENDA = "/api/v1/agenda";

    @BeforeEach
    void fixClock() {
        at("2027-01-15T15:00:00Z");
    }

    @Test
    void agendaListsTheMonth() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, AGENDA + "?month=2027-01", null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.month")).isEqualTo("2027-01");
        assertThat((String) json(result, "$.today")).isEqualTo("2027-01-15");
        // o cancelado (25/01) fica de fora; a Feira, parcialmente quitada e vencida, aparece atrasada
        assertThat((List<String>) json(result, "$.entries[*].description"))
                .containsExactly("Aluguel atrasado", "Feira", "Internet");
        assertThat((String) json(result, "$.entries[1].status")).isEqualTo("OVERDUE");
        assertThat((List<String>) json(send(s, HttpMethod.GET, AGENDA + "?month=2027-02", null),
                "$.entries[*].description")).containsExactly("Freela", "Fatura Nubank — fevereiro/2027");
    }

    @Test
    void currentMonthByDefault() {
        Scenario s = scenario("Ana");

        assertThat((String) json(send(s, HttpMethod.GET, AGENDA, null), "$.month")).isEqualTo("2027-01");
    }

    @Test
    void projectionAddsEachEntryOnItsDay() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, AGENDA + "?month=2027-01", null);

        List<String> dates = json(result, "$.projection[*].date");
        assertThat(dates).hasSize(17);
        assertThat(dates.getFirst()).isEqualTo("2027-01-15");
        assertThat(dates.getLast()).isEqualTo("2027-01-31");
        assertThat((String) json(result, "$.projection[0].balance")).isEqualTo("5540.00");
        assertThat((String) json(result, "$.projection[4].balance")).isEqualTo("5540.00");
        assertThat((String) json(result, "$.projection[5].balance")).isEqualTo("5440.00");
        MvcTestResult february = send(s, HttpMethod.GET, AGENDA + "?month=2027-02", null);
        assertThat((String) json(february, "$.projection[0].date")).isEqualTo("2027-02-01");
        assertThat((String) json(february, "$.projection[0].balance")).isEqualTo("5440.00");
        assertThat((String) json(february, "$.projection[4].balance")).isEqualTo("5940.00");
        assertThat((String) json(february, "$.projection[9].balance")).isEqualTo("5640.00");
    }

    @Test
    void pastMonthHasNoProjection() {
        Scenario s = scenario("Ana");

        assertThat((List<Object>) json(send(s, HttpMethod.GET, AGENDA + "?month=2026-12", null), "$.projection"))
                .isEmpty();
    }

    @Test
    void invalidMonth() {
        Scenario s = scenario("Ana");

        MvcTestResult result = send(s, HttpMethod.GET, AGENDA + "?month=2027-13", null);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.errors.month")).isEqualTo("Use o formato aaaa-mm.");
    }

    /** Às 22:30 de 15/01 em Campo Grande já é 16/01 em UTC: vale o dia do espaço (RN-80). */
    @Test
    void usesTheSpaceToday() {
        Scenario s = scenario("Ana");
        at("2027-01-16T02:30:00Z");
        RegisteredUser again = loginAgain(s.user());

        MvcTestResult result = call(HttpMethod.GET, AGENDA + "?month=2027-01", again, s.tenant(), null);

        assertThat((String) json(result, "$.today")).isEqualTo("2027-01-15");
        assertThat((String) json(result, "$.projection[0].date")).isEqualTo("2027-01-15");
    }
}
