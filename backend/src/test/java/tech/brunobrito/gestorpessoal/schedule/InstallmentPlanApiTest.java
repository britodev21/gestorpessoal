package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.plan;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;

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

/** Parcelamentos de boleto e carnê (docs/architecture.md §10.5, RN-30 a RN-37). */
class InstallmentPlanApiTest extends IntegrationTest {

    static final String PLANS = "/api/v1/installment-plans";
    static final String ENTRIES = "/api/v1/scheduled-entries";
    static final LocalDate JAN_31 = LocalDate.parse("2027-01-31");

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

    /** Geladeira de R$ 1.000,00 em 3x, a primeira em 31/01/2027. */
    private String fridge(Session s) {
        MvcTestResult result = send(s, HttpMethod.POST, PLANS, plan("Geladeira", "1000", 3, JAN_31,
                category(s, "Moradia")));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult get(Session s, String id) {
        return send(s, HttpMethod.GET, PLANS + "/" + id, null);
    }

    private List<String> entryIds(Session s, String planId) {
        return json(get(s, planId), "$.installments[*].entry.id");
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
    void createsPlanFromTotalWithCentsOnTheFirst() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, PLANS, plan("Geladeira", "1000", 3, JAN_31,
                category(s, "Moradia")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(PLANS + "/" + id);
        assertThat((String) json(result, "$.totalAmount")).isEqualTo("1000.00");
        assertThat((String) json(result, "$.status")).isEqualTo("ACTIVE");
        assertThat((Integer) json(result, "$.paidCount")).isZero();
        assertThat((String) json(result, "$.nextDueDate")).isEqualTo("2027-01-31");

        MvcTestResult detail = get(s, id);
        assertThat((List<Integer>) json(detail, "$.installments[*].number")).containsExactly(1, 2, 3);
        assertThat((List<String>) json(detail, "$.installments[*].amount"))
                .containsExactly("333.34", "333.33", "333.33");
        assertThat((List<String>) json(detail, "$.installments[*].dueDate"))
                .containsExactly("2027-01-31", "2027-02-28", "2027-03-31");
        assertThat((List<String>) json(detail, "$.installments[*].entry.amount"))
                .containsExactly("333.34", "333.33", "333.33");
        assertThat((List<String>) json(detail, "$.installments[*].entry.status")).containsOnly("PENDING");

        MvcTestResult entries = send(s, HttpMethod.GET, ENTRIES + "?direction=OUT", null);
        assertThat((List<String>) json(entries, "$.items[*].description"))
                .containsExactly("Geladeira (1/3)", "Geladeira (2/3)", "Geladeira (3/3)");
        assertThat((List<String>) json(entries, "$.items[*].sourceType")).containsOnly("INSTALLMENT");
        assertThat((List<String>) json(entries, "$.items[*].installmentPlanId")).containsOnly(id);
        assertThat((List<Integer>) json(entries, "$.items[*].installmentNumber")).containsExactly(1, 2, 3);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE");
    }

    @Test
    void createsPlanFromInstallmentAmount() {
        Session s = newSession("Ana");
        Map<String, Object> body = plan("Curso", null, 4, JAN_31, category(s, "Moradia"));
        body.put("installmentAmount", "150");

        MvcTestResult result = send(s, HttpMethod.POST, PLANS, body);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.totalAmount")).isEqualTo("600.00");
        assertThat((List<String>) json(get(s, json(result, "$.id")), "$.installments[*].amount"))
                .containsOnly("150.00");
    }

    @Test
    void rejectsInvalidPlan() {
        Session s = newSession("Ana");
        String housing = category(s, "Moradia");
        Map<String, Object> both = plan("Geladeira", "1000", 3, JAN_31, category(s, "Salário"));
        both.put("installmentAmount", "100");
        Map<String, Object> neither = plan("Geladeira", null, 3, JAN_31, housing);

        MvcTestResult bothResult = send(s, HttpMethod.POST, PLANS, both);
        MvcTestResult neitherResult = send(s, HttpMethod.POST, PLANS, neither);
        MvcTestResult zero = send(s, HttpMethod.POST, PLANS, plan("Geladeira", "1000", 0, JAN_31, housing));
        MvcTestResult tooMany = send(s, HttpMethod.POST, PLANS, plan("Geladeira", "1000", 481, JAN_31, housing));
        MvcTestResult tiny = send(s, HttpMethod.POST, PLANS, plan("Geladeira", "0.02", 3, JAN_31, housing));

        assertThat(bothResult).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(bothResult, "totalAmount")).isEqualTo("Informe só um: o valor total ou o valor da parcela.");
        assertThat(fieldError(bothResult, "categoryId")).isEqualTo("Escolha uma categoria de despesa.");
        assertThat(fieldError(neitherResult, "totalAmount")).isEqualTo("Informe o valor total ou o valor da parcela.");
        assertThat(fieldError(zero, "installmentCount")).isEqualTo("Use de 1 a 480 parcelas.");
        assertThat(fieldError(tooMany, "installmentCount")).isEqualTo("Use de 1 a 480 parcelas.");
        assertThat(fieldError(tiny, "totalAmount")).isEqualTo("Cada parcela ficaria abaixo de R$ 0,01.");
        assertThat((List<String>) json(send(s, HttpMethod.GET, PLANS, null), "$[*].id")).isEmpty();
    }

    /** O cronograma original não muda; o lançamento guarda o valor e o vencimento renegociados (RN-30). */
    @Test
    void renegotiatedInstallmentShowsBothValues() {
        Session s = newSession("Ana");
        String id = fridge(s);
        List<String> entries = entryIds(s, id);
        Map<String, Object> renegotiated = entry("OUT", "Geladeira (2/3)", "310", LocalDate.parse("2027-03-05"),
                category(s, "Moradia"));
        assertThat(send(s, HttpMethod.PUT, ENTRIES + "/" + entries.get(1), renegotiated)).hasStatus(HttpStatus.OK);

        MvcTestResult detail = get(s, id);

        assertThat((String) json(detail, "$.installments[1].amount")).isEqualTo("333.33");
        assertThat((String) json(detail, "$.installments[1].dueDate")).isEqualTo("2027-02-28");
        assertThat((String) json(detail, "$.installments[1].entry.amount")).isEqualTo("310.00");
        assertThat((String) json(detail, "$.installments[1].entry.dueDate")).isEqualTo("2027-03-05");

        String account = account(s);
        pay(s, account, entries.get(0), "333.34");
        pay(s, account, entries.get(1), "310.00");
        pay(s, account, entries.get(2), "333.33");
        MvcTestResult finished = get(s, id);
        assertThat((String) json(finished, "$.status")).isEqualTo("FINISHED");
        assertThat((Integer) json(finished, "$.paidCount")).isEqualTo(3);
        assertThat((Object) json(finished, "$.nextDueDate")).isNull();
    }

    @Test
    void cancelKeepsEntriesWithSettlements() {
        Session s = newSession("Ana");
        String id = fridge(s);
        List<String> entries = entryIds(s, id);
        String account = account(s);
        pay(s, account, entries.get(0), "333.34");
        pay(s, account, entries.get(1), "100.00");

        MvcTestResult noReason = send(s, HttpMethod.POST, PLANS + "/" + id + "/cancel", Map.of());
        MvcTestResult result = send(s, HttpMethod.POST, PLANS + "/" + id + "/cancel",
                Map.of("reason", "Comprei à vista"));

        assertThat(noReason).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(noReason, "reason")).isEqualTo("Informe o motivo.");
        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.status")).isEqualTo("CANCELED");
        assertThat((String) json(result, "$.cancelReason")).isEqualTo("Comprei à vista");
        assertThat((Integer) json(result, "$.paidCount")).isEqualTo(1);
        MvcTestResult detail = get(s, id);
        assertThat((List<String>) json(detail, "$.installments[*].entry.status"))
                .containsExactly("PAID", "PARTIALLY_PAID", "CANCELED");
        assertThat((String) json(send(s, HttpMethod.GET, ENTRIES + "/" + entries.get(2), null), "$.cancelReason"))
                .isEqualTo("Parcelamento cancelado: Comprei à vista");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "CANCEL");
        assertThat(auditActions(s.tenantId(), UUID.fromString(entries.get(2)))).containsExactly("CANCEL");

        MvcTestResult again = send(s, HttpMethod.POST, PLANS + "/" + id + "/cancel", Map.of("reason", "de novo"));
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(again, "$.title")).isEqualTo("Parcelamento cancelado");
    }

    @Test
    void listsNewestFirst() {
        Session s = newSession("Ana");
        String first = fridge(s);
        String second = fridge(s);

        MvcTestResult list = send(s, HttpMethod.GET, PLANS, null);

        assertThat((List<String>) json(list, "$[*].id")).containsExactly(second, first);
        assertThat((List<Object>) json(list, "$[*].installments")).containsOnlyNulls();
    }

    @Test
    void otherTenantsPlanIsNotFound() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");
        String id = fridge(ana);

        MvcTestResult result = get(bia, id);
        MvcTestResult cancel = send(bia, HttpMethod.POST, PLANS + "/" + id + "/cancel", Map.of("reason", "x"));

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat((String) json(result, "$.title")).isEqualTo("Parcelamento não encontrado");
        assertThat(cancel).hasStatus(HttpStatus.NOT_FOUND);
    }
}
