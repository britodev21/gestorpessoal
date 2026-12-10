package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.recurrence;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceJob;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Alterar e encerrar uma regra (RN-25, RN-26), e o que acontece com os lançamentos já gerados. */
class RecurrenceChangeTest extends IntegrationTest {

    static final String RECURRENCES = "/api/v1/recurrences";
    static final String ENTRIES = "/api/v1/scheduled-entries";

    @Autowired
    RecurrenceJob job;

    /** O usuário muda quando o relógio avança (o token anterior vence). */
    private static final class Session {
        RegisteredUser user;
        final String tenant;

        Session(RegisteredUser user, String tenant) {
            this.user = user;
            this.tenant = tenant;
        }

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
        return call(method, uri, s.user, s.tenant, body);
    }

    private Map<String, Object> internetBody(Session s) {
        return recurrence("OUT", "Internet", "120", categoryIdByName(s.user, s.tenant, "Moradia"), "MONTHLY", 1,
                LocalDate.parse("2026-12-05"));
    }

    /** Internet todo dia 5 desde 05/12/2026: hoje (08/12) gera 05/01 e 05/02/2027. */
    private String internet(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /** Avança até 10/01/2027 e roda o job: entra 05/03/2027. */
    private void advanceToJanuary10(Session s) {
        clock.advance(Duration.ofDays(33));
        s.user = loginAgain(s.user);
        job.run();
    }

    private Map<String, Object> update(Session s, String id, Map<String, Object> changes) {
        Map<String, Object> body = internetBody(s);
        body.putAll(changes);
        return body;
    }

    /** Id do lançamento gerado para a data. */
    private String entryOn(Session s, String ruleId, String dueDate) {
        List<String> ids = json(send(s, HttpMethod.GET, RECURRENCES + "/" + ruleId, null),
                "$.entries[?(@.dueDate == '" + dueDate + "')].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    private MvcTestResult entry(Session s, String id) {
        return send(s, HttpMethod.GET, ENTRIES + "/" + id, null);
    }

    private String account(Session s) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", "Nubank", "type", "BANK"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private void pay(Session s, String account, String entryId, String amount) {
        assertThat(send(s, HttpMethod.POST, "/api/v1/settlements",
                settlement(account, List.of(allocation(entryId, amount))))).hasStatus(HttpStatus.CREATED);
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    @Test
    void updateAffectsOnlyFutureOccurrences() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));

        MvcTestResult result = send(s, HttpMethod.PUT, RECURRENCES + "/" + id, update(s, id, Map.of("amount", "150")));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.amount")).isEqualTo("150.00");
        assertThat((List<String>) json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[*].amount"))
                .containsOnly("120.00");
        advanceToJanuary10(s);
        assertThat((String) json(entry(s, entryOn(s, id, "2027-03-05")), "$.amount")).isEqualTo("150.00");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "UPDATE");
    }

    @Test
    void applyToPendingChangesOnlyPendingFromToday() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));
        advanceToJanuary10(s);
        String january = entryOn(s, id, "2027-01-05");
        String february = entryOn(s, id, "2027-02-05");
        String march = entryOn(s, id, "2027-03-05");
        pay(s, account(s), february, "50.00");
        Map<String, Object> body = update(s, id, Map.of("amount", "150", "description", "Fibra"));
        body.put("applyToPending", true);

        MvcTestResult result = send(s, HttpMethod.PUT, RECURRENCES + "/" + id, body);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(entry(s, january), "$.amount")).isEqualTo("120.00");
        assertThat((String) json(entry(s, february), "$.amount")).isEqualTo("120.00");
        MvcTestResult changed = entry(s, march);
        assertThat((String) json(changed, "$.amount")).isEqualTo("150.00");
        assertThat((String) json(changed, "$.description")).isEqualTo("Fibra");
        assertThat(auditActions(s.tenantId(), UUID.fromString(march))).containsExactly("UPDATE");
        assertThat(auditActions(s.tenantId(), UUID.fromString(february))).isEmpty();
    }

    @Test
    void scheduleFieldsCannotChange() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));

        MvcTestResult result = send(s, HttpMethod.PUT, RECURRENCES + "/" + id, update(s, id, Map.of(
                "direction", "IN", "frequency", "WEEKLY", "intervalCount", 2, "startDate", "2026-12-06")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "direction")).isEqualTo("A direção não muda.");
        assertThat(fieldError(result, "frequency")).isEqualTo("A frequência não muda.");
        assertThat(fieldError(result, "intervalCount")).isEqualTo("O intervalo não muda.");
        assertThat(fieldError(result, "startDate")).isEqualTo("O início não muda.");
        assertThat((Map<String, Object>) json(result, "$.errors")).hasSize(4);
    }

    @Test
    void anticipatingTheEndCancelsOnlyPendingWhenAsked() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));
        advanceToJanuary10(s);
        String account = account(s);
        String january = entryOn(s, id, "2027-01-05");
        String february = entryOn(s, id, "2027-02-05");
        String march = entryOn(s, id, "2027-03-05");
        pay(s, account, january, "120.00");
        pay(s, account, february, "50.00");

        MvcTestResult kept = send(s, HttpMethod.PUT, RECURRENCES + "/" + id,
                update(s, id, Map.of("endDate", "2027-01-20")));

        assertThat(kept).hasStatus(HttpStatus.OK);
        assertThat((Object) json(kept, "$.nextOccurrence")).isNull();
        assertThat((String) json(entry(s, march), "$.status")).isEqualTo("PENDING");

        Map<String, Object> body = update(s, id, Map.of("endDate", "2027-01-20"));
        body.put("cancelPendingAfterEnd", true);
        assertThat(send(s, HttpMethod.PUT, RECURRENCES + "/" + id, body)).hasStatus(HttpStatus.OK);

        assertThat((String) json(entry(s, january), "$.status")).isEqualTo("PAID");
        assertThat((String) json(entry(s, february), "$.status")).isEqualTo("PARTIALLY_PAID");
        MvcTestResult canceled = entry(s, march);
        assertThat((String) json(canceled, "$.status")).isEqualTo("CANCELED");
        assertThat((String) json(canceled, "$.cancelReason")).isEqualTo("Recorrência encerrada");
        assertThat(auditActions(s.tenantId(), UUID.fromString(march))).containsExactly("CANCEL");
    }

    @Test
    void extendingTheEndGeneratesAgain() {
        Session s = newSession("Ana");
        Map<String, Object> body = internetBody(s);
        body.put("endDate", "2027-01-20");
        String id = internet(s, body);

        MvcTestResult result = send(s, HttpMethod.PUT, RECURRENCES + "/" + id, update(s, id, Map.of()));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.nextOccurrence")).isEqualTo("2027-03-05");
        assertThat((List<String>) json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[*].dueDate"))
                .containsExactly("2027-02-05", "2027-01-05");
    }

    @Test
    void endStopsTheRule() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));

        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES + "/" + id + "/end", Map.of("cancelPending", true));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(result, "$.active")).isFalse();
        assertThat((Object) json(result, "$.nextOccurrence")).isNull();
        MvcTestResult detail = send(s, HttpMethod.GET, RECURRENCES + "/" + id, null);
        assertThat((List<String>) json(detail, "$.entries[*].status")).containsOnly("CANCELED");
        assertThat((List<String>) json(detail, "$.entries[*].cancelReason")).containsOnly("Recorrência encerrada");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "END");

        MvcTestResult again = send(s, HttpMethod.POST, RECURRENCES + "/" + id + "/end", Map.of("cancelPending", true));
        MvcTestResult edited = send(s, HttpMethod.PUT, RECURRENCES + "/" + id, update(s, id, Map.of()));
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(again, "$.title")).isEqualTo("Recorrência encerrada");
        assertThat(edited).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void endWithoutCancelKeepsTheEntries() {
        Session s = newSession("Ana");
        String id = internet(s, internetBody(s));

        assertThat(send(s, HttpMethod.POST, RECURRENCES + "/" + id + "/end", Map.of())).hasStatus(HttpStatus.OK);

        assertThat((List<String>) json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[*].status"))
                .containsOnly("PENDING");
        advanceToJanuary10(s);
        assertThat((List<String>) json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[*].dueDate"))
                .hasSize(2);
    }
}
