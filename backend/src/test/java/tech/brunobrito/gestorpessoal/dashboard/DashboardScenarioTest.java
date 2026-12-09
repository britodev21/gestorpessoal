package tech.brunobrito.gestorpessoal.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;
import static tech.brunobrito.gestorpessoal.support.Cards.purchase;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * O cenário do dashboard e da agenda (docs/superpowers/plans/2026-12-09-fase-6-dashboard-agenda.md, Task 1), com o
 * relógio em 15/01/2027, 11:00 de Campo Grande.
 */
abstract class DashboardScenarioTest extends IntegrationTest {

    /** Usuário com o cenário; os ids que os testes usam. */
    record Scenario(RegisteredUser user, String tenant, String bank, String card, String invoiceEntry) {
    }

    void at(String instant) {
        clock.set(Instant.parse(instant));
    }

    MvcTestResult send(Scenario s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String created(RegisteredUser user, String tenant, String uri, Object body) {
        MvcTestResult result = call(HttpMethod.POST, uri, user, tenant, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /**
     * Banco (saldo inicial 1000 em 01/12/2026), Carteira, receita de 5000 e despesa de 200 em janeiro, Aluguel
     * atrasado (150, 10/01), Internet (100, 20/01), Freela a receber (500, 05/02), Feira (100, 12/01) quitada em 70
     * com 15 de juros e 5 de desconto, um lançamento cancelado (40, 25/01), compra de 300 no cartão em 15/01 e
     * transferência de 50 do Banco para a Carteira.
     */
    Scenario scenario(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        String housing = categoryIdByName(user, tenant, "Moradia");
        String food = categoryIdByName(user, tenant, "Alimentação");
        String salary = categoryIdByName(user, tenant, "Salário");
        String bank = created(user, tenant, "/api/v1/accounts", Map.of("name", "Banco", "type", "BANK"));
        String wallet = created(user, tenant, "/api/v1/accounts", Map.of("name", "Carteira", "type", "CASH"));
        created(user, tenant, "/api/v1/transactions", on(opening(bank, "1000"), LocalDate.parse("2026-12-01")));
        created(user, tenant, "/api/v1/transactions",
                on(movement("INCOME", bank, null, salary, "5000"), LocalDate.parse("2027-01-05")));
        created(user, tenant, "/api/v1/transactions",
                on(movement("EXPENSE", bank, null, housing, "200"), LocalDate.parse("2027-01-06")));
        created(user, tenant, "/api/v1/transactions",
                on(movement("TRANSFER", bank, wallet, null, "50"), LocalDate.parse("2027-01-14")));

        String entries = "/api/v1/scheduled-entries";
        created(user, tenant, entries, entry("OUT", "Aluguel atrasado", "150", LocalDate.parse("2027-01-10"), housing));
        created(user, tenant, entries, entry("OUT", "Internet", "100", LocalDate.parse("2027-01-20"), housing));
        created(user, tenant, entries, entry("IN", "Freela", "500", LocalDate.parse("2027-02-05"), salary));
        String market = created(user, tenant, entries, entry("OUT", "Feira", "100", LocalDate.parse("2027-01-12"), food));
        String canceled = created(user, tenant, entries,
                entry("OUT", "Cancelado", "40", LocalDate.parse("2027-01-25"), housing));
        assertThat(call(HttpMethod.POST, entries + "/" + canceled + "/cancel", user, tenant,
                Map.of("reason", "Não vai mais"))).hasStatus(HttpStatus.OK);
        Map<String, Object> part = allocation(market, "70");
        part.put("interestAmount", "15");
        part.put("discountAmount", "5");
        Map<String, Object> paid = settlement(bank, List.of(part));
        paid.put("date", "2027-01-12");
        created(user, tenant, "/api/v1/settlements", paid);

        MvcTestResult card = call(HttpMethod.POST, CARDS, user, tenant, nubank());
        String cardId = json(card, "$.id");
        created(user, tenant, "/api/v1/transactions",
                purchase(json(card, "$.accountId"), food, "300", LocalDate.parse("2027-01-15"), null));
        String invoiceEntry = json(call(HttpMethod.GET, CARDS + "/" + cardId + "/invoices/2027-02", user, tenant, null),
                "$.entryId");
        return new Scenario(user, tenant, bank, cardId, invoiceEntry);
    }
}
