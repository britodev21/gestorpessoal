package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Lançamentos previstos: cadastro, lista, edição e cancelamento (docs/architecture.md §10.4, RN-10 a RN-14, RN-18). */
class ScheduledEntryApiTest extends IntegrationTest {

    static final String ENTRIES = "/api/v1/scheduled-entries";

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String account(Session s, String name) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", name, "type", "BANK"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String category(Session s, String name) {
        return categoryIdByName(s.user(), s.tenant(), name);
    }

    private String create(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String rent(Session s, String amount, LocalDate due) {
        return create(s, entry("OUT", "Aluguel", amount, due, category(s, "Moradia")));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    private List<String> descriptions(Session s, String query) {
        return json(send(s, HttpMethod.GET, ENTRIES + query, null), "$.items[*].description");
    }

    @Test
    void createsPayableWithFields() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank");
        Map<String, Object> body = entry("OUT", "Aluguel", "1500", today().plusDays(5), category(s, "Moradia"));
        body.put("accountId", nubank);
        body.put("issueDate", today().toString());
        body.put("notes", "apartamento 12");

        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, body);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(ENTRIES + "/" + id);
        assertThat((String) json(result, "$.direction")).isEqualTo("OUT");
        assertThat((String) json(result, "$.status")).isEqualTo("PENDING");
        assertThat((String) json(result, "$.amount")).isEqualTo("1500.00");
        assertThat((String) json(result, "$.paidAmount")).isEqualTo("0.00");
        assertThat((String) json(result, "$.remainingAmount")).isEqualTo("1500.00");
        assertThat((String) json(result, "$.dueDate")).isEqualTo(today().plusDays(5).toString());
        assertThat((String) json(result, "$.issueDate")).isEqualTo(today().toString());
        assertThat((String) json(result, "$.accountId")).isEqualTo(nubank);
        assertThat((String) json(result, "$.notes")).isEqualTo("apartamento 12");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE");
    }

    @Test
    void rejectsInvalidFieldsTogether() {
        Session s = newSession("Ana");
        Map<String, Object> body = entry(null, " ", "0.00", null, null);

        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "direction")).isEqualTo("Escolha se é a pagar ou a receber.");
        assertThat(fieldError(result, "description")).isEqualTo("Informe a descrição.");
        assertThat(fieldError(result, "amount")).isEqualTo("O valor deve ser maior que zero.");
        assertThat(fieldError(result, "dueDate")).isEqualTo("Informe o vencimento.");
        assertThat(fieldError(result, "categoryId")).isEqualTo("Escolha a categoria.");
    }

    /** A categoria tem o tipo da direção (RN-18). */
    @Test
    void categoryMustMatchTheDirection() {
        Session s = newSession("Ana");

        MvcTestResult payable = send(s, HttpMethod.POST, ENTRIES,
                entry("OUT", "Aluguel", "10.00", today(), category(s, "Salário")));
        MvcTestResult receivable = send(s, HttpMethod.POST, ENTRIES,
                entry("IN", "Salário", "10.00", today(), category(s, "Moradia")));

        assertThat(fieldError(payable, "categoryId")).isEqualTo("Escolha uma categoria de despesa.");
        assertThat(fieldError(receivable, "categoryId")).isEqualTo("Escolha uma categoria de receita.");
    }

    @Test
    void rejectsArchivedOrForeignCategoryAndAccount() {
        Session s = newSession("Ana");
        Session other = newSession("Bia");
        String archivedAccount = account(s, "Antiga");
        send(s, HttpMethod.POST, "/api/v1/accounts/" + archivedAccount + "/archive", null);
        String archivedCategory = category(s, "Lazer");
        send(s, HttpMethod.POST, "/api/v1/categories/" + archivedCategory + "/archive", null);

        Map<String, Object> archived = entry("OUT", "Cinema", "10.00", today(), archivedCategory);
        archived.put("accountId", archivedAccount);
        Map<String, Object> foreign = entry("OUT", "Cinema", "10.00", today(), category(other, "Lazer"));
        foreign.put("accountId", account(other, "Dela"));

        MvcTestResult archivedResult = send(s, HttpMethod.POST, ENTRIES, archived);
        MvcTestResult foreignResult = send(s, HttpMethod.POST, ENTRIES, foreign);

        assertThat(fieldError(archivedResult, "categoryId")).isEqualTo("Esta categoria está arquivada.");
        assertThat(fieldError(archivedResult, "accountId")).isEqualTo("Esta conta está arquivada.");
        assertThat(fieldError(foreignResult, "categoryId")).isEqualTo("Categoria não encontrada.");
        assertThat(fieldError(foreignResult, "accountId")).isEqualTo("Conta não encontrada.");
    }

    /** Conta que já chegou atrasada também entra (§12 item 55), e aparece atrasada (RN-12). */
    @Test
    void pastDueDateIsAcceptedAndOverdue() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES,
                entry("OUT", "Luz", "120.00", today().minusDays(3), category(s, "Contas e serviços")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.status")).isEqualTo("OVERDUE");
    }

    /** Vence hoje não é atraso; o "hoje" é o do fuso do espaço (RN-12, RN-80). */
    @Test
    void overdueUsesTheSpaceToday() {
        // 23:59 de 07/12 em Campo Grande; em UTC já é 08/12
        clock.set(Instant.parse("2026-12-08T03:59:00Z"));
        Session s = newSession("Ana");
        String id = rent(s, "100.00", LocalDate.parse("2026-12-07"));
        assertThat((String) json(send(s, HttpMethod.GET, ENTRIES + "/" + id, null), "$.status")).isEqualTo("PENDING");

        // 00:01 de 08/12 em Campo Grande (o token de 15 minutos continua valendo)
        clock.set(Instant.parse("2026-12-08T04:01:00Z"));

        assertThat((String) json(send(s, HttpMethod.GET, ENTRIES + "/" + id, null), "$.status")).isEqualTo("OVERDUE");
    }

    @Test
    void listsBySituationWithOrderAndTotals() {
        Session s = newSession("Ana");
        Session other = newSession("Bia");
        rent(s, "1000.00", today().plusDays(10));
        create(s, entry("OUT", "Luz", "200.00", today().minusDays(3), category(s, "Contas e serviços")));
        create(s, entry("OUT", "Internet", "50.00", today().plusDays(1), category(s, "Contas e serviços")));
        create(s, entry("IN", "Salário", "5000.00", today(), category(s, "Salário")));
        String gym = create(s, entry("OUT", "Academia", "90.00", today().plusDays(2), category(s, "Saúde")));
        send(s, HttpMethod.POST, ENTRIES + "/" + gym + "/cancel", Map.of("reason", "cancelei o plano"));
        rent(other, "999.00", today());

        MvcTestResult open = send(s, HttpMethod.GET, ENTRIES + "?direction=OUT", null);

        assertThat((List<String>) json(open, "$.items[*].description")).containsExactly("Luz", "Internet", "Aluguel");
        assertThat((Integer) json(open, "$.totalItems")).isEqualTo(3);
        assertThat((String) json(open, "$.totals.open")).isEqualTo("1250.00");
        assertThat((String) json(open, "$.totals.overdue")).isEqualTo("200.00");
        assertThat(descriptions(s, "?direction=OUT&situation=OVERDUE")).containsExactly("Luz");
        assertThat(descriptions(s, "?direction=OUT&situation=CANCELED")).containsExactly("Academia");
        assertThat(descriptions(s, "?direction=IN")).containsExactly("Salário");
    }

    @Test
    void updateChangesFieldsButNotDirection() {
        Session s = newSession("Ana");
        String id = rent(s, "1500.00", today().plusDays(5));

        Map<String, Object> changed = entry("OUT", "Aluguel novo", "1600.00", today().plusDays(6), category(s, "Moradia"));
        changed.put("notes", "reajuste");
        MvcTestResult updated = send(s, HttpMethod.PUT, ENTRIES + "/" + id, changed);

        assertThat(updated).hasStatus(HttpStatus.OK);
        assertThat((String) json(updated, "$.description")).isEqualTo("Aluguel novo");
        assertThat((String) json(updated, "$.amount")).isEqualTo("1600.00");
        assertThat((String) json(updated, "$.notes")).isEqualTo("reajuste");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "UPDATE");

        MvcTestResult turned = send(s, HttpMethod.PUT, ENTRIES + "/" + id,
                entry("IN", "Aluguel novo", "1600.00", today().plusDays(6), category(s, "Salário")));
        assertThat(turned).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(turned, "direction")).isEqualTo("A direção não muda.");
    }

    @Test
    void cancelNeedsReasonAndClosesTheEntry() {
        Session s = newSession("Ana");
        String id = rent(s, "1500.00", today().plusDays(5));
        String cancel = ENTRIES + "/" + id + "/cancel";

        MvcTestResult noReason = send(s, HttpMethod.POST, cancel, Map.of());
        assertThat(noReason).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(noReason, "reason")).isEqualTo("Informe o motivo.");

        MvcTestResult canceled = send(s, HttpMethod.POST, cancel, Map.of("reason", "mudei de casa"));
        assertThat(canceled).hasStatus(HttpStatus.OK);
        assertThat((String) json(canceled, "$.status")).isEqualTo("CANCELED");
        assertThat((String) json(canceled, "$.remainingAmount")).isEqualTo("0.00");
        assertThat((String) json(canceled, "$.cancelReason")).isEqualTo("mudei de casa");
        assertThat((Object) json(canceled, "$.canceledAt")).isNotNull();
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "CANCEL");

        for (MvcTestResult again : List.of(send(s, HttpMethod.POST, cancel, Map.of("reason", "de novo")),
                send(s, HttpMethod.PUT, ENTRIES + "/" + id,
                        entry("OUT", "Aluguel", "1.00", today(), category(s, "Moradia"))))) {
            assertThat(again).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(again, "$.title")).isEqualTo("Lançamento cancelado");
        }
    }

    @Test
    void otherTenantsEntryIsNotFound() {
        Session a = newSession("Ana");
        Session b = newSession("Bia");
        String foreign = ENTRIES + "/" + rent(b, "100.00", today());

        for (MvcTestResult result : List.of(
                send(a, HttpMethod.GET, foreign, null),
                send(a, HttpMethod.PUT, foreign, entry("OUT", "X", "1.00", today(), category(a, "Moradia"))),
                send(a, HttpMethod.POST, foreign + "/cancel", Map.of("reason", "x")),
                send(a, HttpMethod.GET, ENTRIES + "/" + UUID.randomUUID(), null))) {
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
            assertThat((String) json(result, "$.title")).isEqualTo("Lançamento não encontrado");
        }
    }
}
