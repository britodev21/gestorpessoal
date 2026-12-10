package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Cancelar e editar uma quitação; valor do lançamento contra o já quitado (RN-09, RN-13, RN-14, RN-16). */
class SettlementChangeTest extends IntegrationTest {

    private static final String ENTRIES = "/api/v1/scheduled-entries";
    private static final String TRANSACTIONS = "/api/v1/transactions";

    private record Session(RegisteredUser user, String tenant) {
    }

    private Session newSession() {
        RegisteredUser user = registerUser("Ana");
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String account(Session s, String name) {
        String id = json(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", name, "type", "BANK")), "$.id");
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, opening(id, "2000.00"))).hasStatus(HttpStatus.CREATED);
        return id;
    }

    private String payable(Session s, String description, String amount) {
        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, entry("OUT", description, amount, today().plusDays(3),
                categoryIdByName(s.user(), s.tenant(), "Moradia")));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String settle(Session s, String accountId, List<Map<String, Object>> allocations) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/settlements", settlement(accountId, allocations));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private void cancelTransaction(Session s, String id) {
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS + "/" + id + "/cancel", Map.of("reason", "pago em dobro")))
                .hasStatus(HttpStatus.OK);
    }

    private Map<String, Object> entryOf(Session s, String id) {
        return json(send(s, HttpMethod.GET, ENTRIES + "/" + id, null), "$");
    }

    private String balance(Session s, String accountId) {
        return json(send(s, HttpMethod.GET, "/api/v1/accounts/" + accountId, null), "$.balance");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors." + field);
    }

    @Test
    void cancelingASettlementReopensEveryEntry() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String rent = payable(s, "Aluguel", "1500.00");
        String water = payable(s, "Água", "80.00");
        String paid = settle(s, nubank, List.of(allocation(rent, "1500.00"), allocation(water, "40.00")));
        assertThat(entryOf(s, rent)).containsEntry("status", "PAID");
        assertThat(entryOf(s, water)).containsEntry("status", "PARTIALLY_PAID");

        cancelTransaction(s, paid);

        assertThat(entryOf(s, rent)).containsEntry("status", "PENDING").containsEntry("remainingAmount", "1500.00");
        assertThat(entryOf(s, water)).containsEntry("status", "PENDING").containsEntry("paidAmount", "0.00");
        assertThat(balance(s, nubank)).isEqualTo("2000.00");
        assertThat((String) json(send(s, HttpMethod.GET, ENTRIES + "/" + rent, null), "$.settlements[0].status"))
                .isEqualTo("CANCELED");
    }

    @Test
    void cancelingOneOfTwoSettlementsKeepsTheOther() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String rent = payable(s, "Aluguel", "100.00");
        String first = settle(s, nubank, List.of(allocation(rent, "30.00")));
        settle(s, nubank, List.of(allocation(rent, "50.00")));

        cancelTransaction(s, first);

        assertThat(entryOf(s, rent)).containsEntry("status", "PARTIALLY_PAID").containsEntry("paidAmount", "50.00");
    }

    /** A quitação só muda descrição, data, meio de pagamento e observações (RN-09). */
    @Test
    void settlementEditsOnlyDescriptionDateMethodAndNotes() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String other = account(s, "Inter");
        String rent = payable(s, "Aluguel", "1500.00");
        String id = settle(s, nubank, List.of(allocation(rent, "1500.00")));

        Map<String, Object> edit = on(movement("EXPENSE", nubank, null, null, "1500.00"), today().minusDays(1));
        edit.put("description", "Aluguel de dezembro");
        edit.put("paymentMethod", "PIX");
        MvcTestResult edited = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, edit);
        assertThat(edited).hasStatus(HttpStatus.OK);
        assertThat((String) json(edited, "$.description")).isEqualTo("Aluguel de dezembro");
        assertThat((String) json(edited, "$.paymentMethod")).isEqualTo("PIX");
        assertThat((String) json(edited, "$.allocations[0].scheduledEntryId")).isEqualTo(rent);

        MvcTestResult changed = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("INCOME", other, null, categoryIdByName(s.user(), s.tenant(), "Salário"), "10.00"));
        assertThat(changed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(changed, "type")).isEqualTo("O tipo da quitação não muda.");
        assertThat(fieldError(changed, "accountId")).isEqualTo("A conta da quitação não muda.");
        assertThat(fieldError(changed, "amount")).isEqualTo("O valor da quitação não muda. Cancele e registre de novo.");
        assertThat(fieldError(changed, "categoryId")).isEqualTo("A quitação não tem categoria.");
        assertThat(entryOf(s, rent)).containsEntry("status", "PAID");
    }

    /** O valor não fica abaixo do já quitado; igual a ele, o lançamento passa a quitado (RN-14). */
    @Test
    void amountDownToPaidMarksPaid() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String rent = payable(s, "Aluguel", "100.00");
        settle(s, nubank, List.of(allocation(rent, "60.00")));
        String category = categoryIdByName(s.user(), s.tenant(), "Moradia");

        MvcTestResult below = send(s, HttpMethod.PUT, ENTRIES + "/" + rent, entry("OUT", "Aluguel", "50.00", today(), category));
        assertThat(below).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(below, "amount")).isEqualTo("O valor não pode ficar abaixo do já quitado.");

        MvcTestResult equal = send(s, HttpMethod.PUT, ENTRIES + "/" + rent, entry("OUT", "Aluguel", "60.00", today(), category));
        assertThat(equal).hasStatus(HttpStatus.OK);
        assertThat((String) json(equal, "$.status")).isEqualTo("PAID");

        MvcTestResult afterPaid = send(s, HttpMethod.PUT, ENTRIES + "/" + rent, entry("OUT", "Aluguel", "70.00", today(), category));
        assertThat(afterPaid).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(afterPaid, "$.title")).isEqualTo("Lançamento quitado");
    }

    @Test
    void paidEntryCannotBeCanceledUntilTheSettlementIs() {
        Session s = newSession();
        String nubank = account(s, "Nubank");
        String rent = payable(s, "Aluguel", "100.00");
        String paid = settle(s, nubank, List.of(allocation(rent, "100.00")));
        String cancel = ENTRIES + "/" + rent + "/cancel";

        MvcTestResult refused = send(s, HttpMethod.POST, cancel, Map.of("reason", "não devo mais"));
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(refused, "$.title")).isEqualTo("Lançamento quitado");

        cancelTransaction(s, paid);

        assertThat(send(s, HttpMethod.POST, cancel, Map.of("reason", "não devo mais"))).hasStatus(HttpStatus.OK);
        assertThat(entryOf(s, rent)).containsEntry("status", "CANCELED");
    }
}
