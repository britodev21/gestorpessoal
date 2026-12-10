package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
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

/** Quitações na lista de movimentações (RN-17) e a sugestão de quitação (RN-19). */
class SettlementListTest extends IntegrationTest {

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

    private String account(Session s) {
        String id = json(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", "Nubank", "type", "BANK")), "$.id");
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, opening(id, "5000.00"))).hasStatus(HttpStatus.CREATED);
        return id;
    }

    private String category(Session s, String name) {
        return categoryIdByName(s.user(), s.tenant(), name);
    }

    private String create(Session s, String direction, String description, String amount, LocalDate due,
                          String category) {
        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES,
                entry(direction, description, amount, due, category(s, category)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String settle(Session s, String accountId, List<Map<String, Object>> allocations) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/settlements", settlement(accountId, allocations));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    private String month() {
        return "from=" + today().withDayOfMonth(1) + "&to=" + today();
    }

    @Test
    void listShowsSettlementWithItsAllocations() {
        Session s = newSession();
        String nubank = account(s);
        String rent = create(s, "OUT", "Aluguel", "100.00", today(), "Moradia");
        String id = settle(s, nubank, List.of(allocation(rent, "100.00")));

        MvcTestResult list = send(s, HttpMethod.GET, TRANSACTIONS + "?" + month() + "&type=EXPENSE", null);

        assertThat((String) json(list, "$.items[0].id")).isEqualTo(id);
        assertThat((String) json(list, "$.items[0].allocations[0].description")).isEqualTo("Aluguel");
        assertThat((String) json(list, "$.items[0].allocations[0].categoryId")).isEqualTo(category(s, "Moradia"));
    }

    /** O pagamento do aluguel aparece em "Moradia", e o total conta só a parte de Moradia (§12 item 61). */
    @Test
    void categoryFilterCountsOnlyThatCategoryPart() {
        Session s = newSession();
        String nubank = account(s);
        String rent = create(s, "OUT", "Aluguel", "100.00", today(), "Moradia");
        String food = create(s, "OUT", "Feira", "30.00", today(), "Alimentação");
        settle(s, nubank, List.of(allocation(rent, "100.00"), allocation(food, "30.00")));
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", nubank, null, category(s, "Moradia"), "20.00")))
                .hasStatus(HttpStatus.CREATED);

        MvcTestResult housing = send(s, HttpMethod.GET,
                TRANSACTIONS + "?" + month() + "&categoryId=" + category(s, "Moradia"), null);
        MvcTestResult all = send(s, HttpMethod.GET, TRANSACTIONS + "?" + month() + "&type=EXPENSE", null);

        assertThat((Integer) json(housing, "$.totalItems")).isEqualTo(2);
        assertThat((String) json(housing, "$.totals.expense")).isEqualTo("120.00");
        assertThat((String) json(all, "$.totals.expense")).isEqualTo("150.00");
    }

    @Test
    void matchesFindOpenEntriesWithTheSameRemainingWithinSevenDays() {
        Session s = newSession();
        String nubank = account(s);
        create(s, "OUT", "Dentro do prazo", "100.00", today().plusDays(7), "Moradia");
        create(s, "OUT", "Longe demais", "100.00", today().plusDays(8), "Moradia");
        create(s, "OUT", "Outro valor", "99.00", today(), "Moradia");
        create(s, "IN", "A receber", "100.00", today(), "Salário");
        String paid = create(s, "OUT", "Já pago", "100.00", today(), "Moradia");
        settle(s, nubank, List.of(allocation(paid, "100.00")));
        String partial = create(s, "OUT", "Parcial", "150.00", today().minusDays(7), "Moradia");
        settle(s, nubank, List.of(allocation(partial, "50.00")));

        MvcTestResult result = send(s, HttpMethod.GET,
                ENTRIES + "/matches?direction=OUT&amount=100.00&date=" + today(), null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((List<String>) json(result, "$[*].description")).containsExactly("Parcial", "Dentro do prazo");
        assertThat((String) json(result, "$[0].remainingAmount")).isEqualTo("100.00");
    }
}
