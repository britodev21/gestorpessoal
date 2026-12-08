package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.recurrence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Recorrências: criar, ver e listar, com a geração do horizonte (docs/architecture.md §10.5, RN-20 a RN-23). */
class RecurrenceApiTest extends IntegrationTest {

    static final String RECURRENCES = "/api/v1/recurrences";
    /** Hoje é 08/12/2026 em Campo Grande; o horizonte vai até 06/02/2027. */
    static final LocalDate TODAY = LocalDate.parse("2026-12-08");

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2026-12-08T15:00:00Z"));
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String category(Session s, String name) {
        return categoryIdByName(s.user(), s.tenant(), name);
    }

    private Map<String, Object> internet(Session s, LocalDate start) {
        return recurrence("OUT", "Internet", "120", category(s, "Moradia"), "MONTHLY", 1, start);
    }

    private String create(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    @Test
    void createsMonthlyRuleAndGeneratesTheHorizon() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, internet(s, LocalDate.parse("2026-12-05")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(RECURRENCES + "/" + id);
        assertThat((String) json(result, "$.nextOccurrence")).isEqualTo("2027-03-05");
        assertThat((Boolean) json(result, "$.active")).isTrue();
        assertThat((String) json(result, "$.frequency")).isEqualTo("MONTHLY");
        assertThat((Integer) json(result, "$.intervalCount")).isEqualTo(1);

        MvcTestResult detail = send(s, HttpMethod.GET, RECURRENCES + "/" + id, null);
        List<String> dueDates = json(detail, "$.entries[*].dueDate");
        assertThat(dueDates).containsExactly("2027-02-05", "2027-01-05");
        assertThat(json(detail, "$.entries[*].sourceType").toString()).isEqualTo("[\"RECURRENCE\",\"RECURRENCE\"]");
        assertThat((List<String>) json(detail, "$.entries[*].recurrenceRuleId")).containsOnly(id);
        assertThat((List<String>) json(detail, "$.entries[*].description")).containsOnly("Internet");
        assertThat((List<String>) json(detail, "$.entries[*].amount")).containsOnly("120.00");
        assertThat((List<String>) json(detail, "$.entries[*].status")).containsOnly("PENDING");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE");
    }

    /** Início no passado só define o dia de referência: nada antes de hoje é gerado (RN-20). */
    @Test
    void pastStartStartsToday() {
        Session s = newSession("Ana");
        Map<String, Object> body = recurrence("OUT", "Café", "8", category(s, "Alimentação"), "DAILY", 1,
                LocalDate.parse("2026-01-01"));

        String id = create(s, body);

        List<String> dueDates = json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[*].dueDate");
        assertThat(dueDates).hasSize(61).last().isEqualTo(TODAY.toString());
        assertThat(dueDates.getFirst()).isEqualTo("2027-02-06");
    }

    @Test
    void rejectsInvalidFieldsTogether() {
        Session s = newSession("Ana");
        Map<String, Object> body = recurrence("OUT", "Internet", "120", category(s, "Salário"), null, 0,
                LocalDate.parse("2027-01-05"));
        body.put("endDate", "2027-01-04");

        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "frequency")).isEqualTo("Escolha a frequência.");
        assertThat(fieldError(result, "intervalCount")).isEqualTo("Use um intervalo de 1 a 99.");

        body.put("frequency", "MONTHLY");
        body.put("intervalCount", 1);
        MvcTestResult business = send(s, HttpMethod.POST, RECURRENCES, body);

        assertThat(business).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(business, "endDate")).isEqualTo("O fim não pode ser antes do início.");
        assertThat(fieldError(business, "categoryId")).isEqualTo("Escolha uma categoria de despesa.");
    }

    @Test
    void endInThePastIsRejected() {
        Session s = newSession("Ana");
        Map<String, Object> body = internet(s, LocalDate.parse("2026-01-05"));
        body.put("endDate", "2026-12-07");

        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "endDate")).isEqualTo("O fim não pode estar no passado.");
    }

    @Test
    void endDateLimitsTheGeneration() {
        Session s = newSession("Ana");
        Map<String, Object> body = internet(s, LocalDate.parse("2026-12-05"));
        body.put("endDate", "2027-01-20");

        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((Object) json(result, "$.nextOccurrence")).isNull();
        List<String> dueDates = json(send(s, HttpMethod.GET, RECURRENCES + "/" + json(result, "$.id"), null),
                "$.entries[*].dueDate");
        assertThat(dueDates).containsExactly("2027-01-05");
    }

    @Test
    void listsActiveFirstAndShowsEntriesOnlyInDetail() {
        Session s = newSession("Ana");
        create(s, internet(s, LocalDate.parse("2027-01-20")));
        Map<String, Object> salary = recurrence("IN", "Salário", "5000", category(s, "Salário"), "MONTHLY", 1,
                LocalDate.parse("2026-12-10"));
        create(s, salary);

        MvcTestResult list = send(s, HttpMethod.GET, RECURRENCES, null);

        assertThat(list).hasStatus(HttpStatus.OK);
        assertThat((List<String>) json(list, "$[*].description")).containsExactly("Salário", "Internet");
        assertThat((List<Object>) json(list, "$[*].entries")).containsOnlyNulls();
        assertThat((String) json(list, "$[0].direction")).isEqualTo("IN");
    }

    @Test
    void otherTenantsRuleIsNotFound() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");
        String id = create(ana, internet(ana, TODAY));

        MvcTestResult result = send(bia, HttpMethod.GET, RECURRENCES + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat((String) json(result, "$.title")).isEqualTo("Recorrência não encontrada");
        assertThat((List<String>) json(send(bia, HttpMethod.GET, RECURRENCES, null), "$[*].id")).isEmpty();
    }
}
