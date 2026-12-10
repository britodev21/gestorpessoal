package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.recurrence;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceGenerator;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceJob;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Geração pelo job diário (RN-22 a RN-24): idempotente, no fuso do espaço, um espaço por vez. */
class RecurrenceGenerationTest extends IntegrationTest {

    static final String RECURRENCES = "/api/v1/recurrences";

    @Autowired
    RecurrenceJob job;

    @Autowired
    RecurrenceGenerator generator;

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

    private String rule(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, RECURRENCES, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /** Internet todo dia 5, a partir de 05/12/2026: hoje gera 05/01 e 05/02/2027. */
    private String internet(Session s) {
        return rule(s, recurrence("OUT", "Internet", "120", categoryIdByName(s.user(), s.tenant(), "Moradia"),
                "MONTHLY", 1, LocalDate.parse("2026-12-05")));
    }

    private List<Map<String, Object>> occurrences(Session s, String ruleId) {
        return TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(st -> jdbc.queryForList(
                "select due_date::text as due, status from scheduled_entries where recurrence_rule_id = ?::uuid "
                        + "order by due_date", ruleId)));
    }

    private List<String> dueDates(Session s, String ruleId) {
        return occurrences(s, ruleId).stream().map(row -> (String) row.get("due")).toList();
    }

    private String nextOccurrence(Session s, String ruleId) {
        return TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(st -> jdbc.queryForObject(
                "select next_occurrence::text from recurrence_rules where id = ?::uuid", String.class, ruleId)));
    }

    /** Volta o ponteiro da regra, como se as ocorrências ainda não tivessem sido geradas. */
    private void rewind(Session s, String ruleId, String date) {
        TenantContextHolder.runInTenant(s.tenantId(), () -> tx.executeWithoutResult(st -> jdbc.update(
                "update recurrence_rules set next_occurrence = ?::date where id = ?::uuid", date, ruleId)));
    }

    @Test
    void jobGeneratesWhatEntersTheHorizon() {
        Session s = newSession("Ana");
        String id = internet(s);
        clock.advance(Duration.ofDays(31));

        job.run();

        assertThat(dueDates(s, id)).containsExactly("2027-01-05", "2027-02-05", "2027-03-05");
        assertThat(nextOccurrence(s, id)).isEqualTo("2027-04-05");
    }

    /** Ocorrência já gerada, mesmo cancelada, não volta (RN-22). */
    @Test
    void generationIgnoresOccurrencesThatAlreadyExist() {
        Session s = newSession("Ana");
        String id = internet(s);
        String january = json(send(s, HttpMethod.GET, RECURRENCES + "/" + id, null), "$.entries[1].id");
        assertThat(send(s, HttpMethod.POST, "/api/v1/scheduled-entries/" + january + "/cancel",
                Map.of("reason", "mudei de plano"))).hasStatus(HttpStatus.OK);
        rewind(s, id, "2027-01-05");

        job.run();

        assertThat(occurrences(s, id)).extracting(row -> row.get("due") + " " + row.get("status"))
                .containsExactly("2027-01-05 CANCELED", "2027-02-05 PENDING");
        assertThat(nextOccurrence(s, id)).isEqualTo("2027-03-05");
    }

    @Test
    void concurrentGenerationsDoNotDuplicate() throws Exception {
        Session s = newSession("Ana");
        String id = internet(s);
        rewind(s, id, "2027-01-05");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> runs = List.of(
                    pool.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return TenantContextHolder.callInTenant(s.tenantId(), generator::generateDueForCurrentTenant);
                    }),
                    pool.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return TenantContextHolder.callInTenant(s.tenantId(), generator::generateDueForCurrentTenant);
                    }));
            start.countDown();
            for (Future<Integer> run : runs) {
                run.get(20, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(dueDates(s, id)).containsExactly("2027-01-05", "2027-02-05");
        assertThat(nextOccurrence(s, id)).isEqualTo("2027-03-05");
    }

    /** Às 22:30 de 08/12 em Campo Grande já é 09/12 em UTC: vale o dia do espaço (RN-80). */
    @Test
    void generationUsesTheSpaceToday() {
        clock.set(Instant.parse("2026-12-09T02:30:00Z"));
        Session s = newSession("Ana");

        String id = rule(s, recurrence("OUT", "Café", "8", categoryIdByName(s.user(), s.tenant(), "Alimentação"),
                "DAILY", 1, LocalDate.parse("2026-12-08")));

        List<String> dates = dueDates(s, id);
        assertThat(dates.getFirst()).isEqualTo("2026-12-08");
        assertThat(dates.getLast()).isEqualTo("2027-02-06");
        assertThat(nextOccurrence(s, id)).isEqualTo("2027-02-07");
    }

    @Test
    void failureInOneSpaceDoesNotStopTheOthers() {
        Session broken = newSession("Ana");
        Session fine = newSession("Bia");
        String brokenRule = internet(broken);
        String fineRule = internet(fine);
        clock.advance(Duration.ofDays(31));
        jdbc.update("update tenants set timezone = 'Invalida/Zona' where id = ?", broken.tenantId());
        try {
            job.run();
        } finally {
            jdbc.update("update tenants set timezone = 'America/Campo_Grande' where id = ?", broken.tenantId());
        }

        assertThat(dueDates(fine, fineRule)).containsExactly("2027-01-05", "2027-02-05", "2027-03-05");
        assertThat(dueDates(broken, brokenRule)).containsExactly("2027-01-05", "2027-02-05");
    }
}
