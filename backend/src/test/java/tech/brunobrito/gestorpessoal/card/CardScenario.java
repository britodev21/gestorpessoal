package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;
import static tech.brunobrito.gestorpessoal.support.Cards.purchase;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Base dos testes do cartão avançado (docs/architecture.md §10.12): usuário com o Nubank (fecha 3, vence 10), a conta
 * "Banco" e a categoria "Alimentação". Hoje é 15/01/2027, e uma compra hoje cai na fatura de fevereiro.
 */
abstract class CardScenario extends IntegrationTest {

    static final String TRANSACTIONS = "/api/v1/transactions";
    static final String ENTRIES = "/api/v1/scheduled-entries";
    static final LocalDate JAN_15 = LocalDate.parse("2027-01-15");

    record Session(RegisteredUser user, String tenant, String card, String cardAccount, String bank, String food,
                   String taxes) {
    }

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        MvcTestResult card = call(HttpMethod.POST, CARDS, user, tenant, nubank());
        assertThat(card).hasStatus(HttpStatus.CREATED);
        MvcTestResult bank = call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Banco", "type", "BANK"));
        assertThat(bank).hasStatus(HttpStatus.CREATED);
        return new Session(user, tenant, json(card, "$.id"), json(card, "$.accountId"), json(bank, "$.id"),
                categoryIdByName(user, tenant, "Alimentação"), categoryIdByName(user, tenant, "Impostos e taxas"));
    }

    MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    String bought(Session s, String amount, LocalDate date) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, purchase(s.cardAccount(), s.food(), amount, date,
                null));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    MvcTestResult refund(Session s, String purchaseId, String amount, LocalDate date) {
        Map<String, Object> body = new HashMap<>();
        body.put("amount", amount);
        body.put("date", date == null ? null : date.toString());
        return send(s, HttpMethod.POST, TRANSACTIONS + "/" + purchaseId + "/refunds", body);
    }

    MvcTestResult invoice(Session s, String month) {
        return send(s, HttpMethod.GET, CARDS + "/" + s.card() + "/invoices/" + month, null);
    }

    String invoiceTotal(Session s, String month) {
        return json(invoice(s, month), "$.totalAmount");
    }

    /** Paga a fatura do mês pela conta Banco: quitação do lançamento dela (RN-96). */
    void pay(Session s, String month, String amount, LocalDate date) {
        String entry = json(invoice(s, month), "$.entryId");
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", s.bank());
        body.put("date", date.toString());
        body.put("description", "Pagamento da fatura");
        body.put("allocations", java.util.List.of(Map.of("scheduledEntryId", entry, "amount", amount)));
        assertThat(send(s, HttpMethod.POST, "/api/v1/settlements", body)).hasStatus(HttpStatus.CREATED);
    }

    static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors['" + field + "']");
    }
}
