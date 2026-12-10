package tech.brunobrito.gestorpessoal.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.Cards;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Empréstimos e financiamentos (docs/architecture.md §10.13, RN-100 a RN-106). Hoje é 15/01/2027. */
class LoanApiTest extends IntegrationTest {

    private static final String LOANS = "/api/v1/loans";

    private record Session(RegisteredUser user, String tenant, String bank, String bills, String salary) {
    }

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        String bank = json(call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Banco", "type", "BANK")), "$.id");
        return new Session(user, tenant, bank, categoryIdByName(user, tenant, "Contas e serviços"),
                categoryIdByName(user, tenant, "Salário"));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private Map<String, Object> price(Session s) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", "Financiamento do carro");
        body.put("lender", "Banco X");
        body.put("principal", "10000");
        body.put("system", "PRICE");
        body.put("interestRate", "0.0149");
        body.put("installmentCount", 12);
        body.put("startDate", "2027-01-15");
        body.put("firstDueDate", "2027-02-10");
        body.put("categoryId", s.bills());
        body.put("accountId", s.bank());
        return body;
    }

    private Map<String, Object> fixed(Session s, String amount, int count) {
        Map<String, Object> body = price(s);
        body.put("name", "Empréstimo do tio");
        body.put("system", "FIXED");
        body.put("interestRate", null);
        body.put("installmentAmount", amount);
        body.put("installmentCount", count);
        body.put("principal", "1000");
        body.put("accountId", null);
        return body;
    }

    private String created(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, LOANS, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String balanceOf(Session s, String accountId) {
        List<String> balances = json(send(s, HttpMethod.GET, "/api/v1/accounts", null),
                "$[?(@.id == '" + accountId + "')].balance");
        return balances.getFirst();
    }

    private void pay(Session s, String entryId, String amount) {
        assertThat(send(s, HttpMethod.POST, "/api/v1/settlements",
                settlement(s.bank(), List.of(allocation(entryId, amount))))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void createsTheScheduleTheInstallmentsAndTheMoneyThatCameIn() {
        Session s = newSession("Ana Empréstimo");

        MvcTestResult result = send(s, HttpMethod.POST, LOANS, price(s));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.balance").isEqualTo("10000.00");
        assertThat(result).bodyJson().extractingPath("$.totalAmount").isEqualTo("10994.73");
        assertThat(result).bodyJson().extractingPath("$.totalInterest").isEqualTo("994.73");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("ACTIVE");
        assertThat(result).bodyJson().extractingPath("$.paidCount").isEqualTo(0);
        assertThat(result).bodyJson().extractingPath("$.installments.length()").isEqualTo(12);
        assertThat(result).bodyJson().extractingPath("$.installments[0].amount").isEqualTo("916.23");
        assertThat(result).bodyJson().extractingPath("$.installments[0].interest").isEqualTo("149.00");
        assertThat(result).bodyJson().extractingPath("$.installments[0].principal").isEqualTo("767.23");
        assertThat(result).bodyJson().extractingPath("$.installments[0].dueDate").isEqualTo("2027-02-10");
        assertThat(result).bodyJson().extractingPath("$.installments[11].dueDate").isEqualTo("2028-01-10");

        MvcTestResult entry = send(s, HttpMethod.GET, "/api/v1/scheduled-entries/"
                + json(result, "$.installments[0].entryId"), null);
        assertThat(entry).bodyJson().extractingPath("$.description").isEqualTo("Financiamento do carro (1/12)");
        assertThat(entry).bodyJson().extractingPath("$.amount").isEqualTo("916.23");
        assertThat(entry).bodyJson().extractingPath("$.categoryId").isEqualTo(s.bills());

        assertThat(balanceOf(s, s.bank())).isEqualTo("10000.00");
        MvcTestResult january = send(s, HttpMethod.GET, "/api/v1/transactions?from=2027-01-01&to=2027-01-31", null);
        assertThat(january).bodyJson().extractingPath("$.totals.income").isEqualTo("0.00");
        assertThat(january).bodyJson().extractingPath("$.items[0].type").isEqualTo("LOAN_DISBURSEMENT");
        assertThat(january).bodyJson().extractingPath("$.items[0].description")
                .isEqualTo("Empréstimo recebido: Financiamento do carro");
        assertThat(send(s, HttpMethod.GET, "/api/v1/installment-plans", null)).bodyJson()
                .extractingPath("$.length()").isEqualTo(0);
    }

    @Test
    void payingAnInstallmentLowersTheBalanceByItsAmortization() {
        Session s = newSession("Bia Empréstimo");
        String loan = created(s, price(s));
        String first = json(send(s, HttpMethod.GET, LOANS + "/" + loan, null), "$.installments[0].entryId");

        pay(s, first, "916.23");

        MvcTestResult result = send(s, HttpMethod.GET, LOANS + "/" + loan, null);
        assertThat(result).bodyJson().extractingPath("$.balance").isEqualTo("9232.77");
        assertThat(result).bodyJson().extractingPath("$.paidCount").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.paidAmount").isEqualTo("916.23");
        assertThat(result).bodyJson().extractingPath("$.nextDueDate").isEqualTo("2027-03-10");
        assertThat(result).bodyJson().extractingPath("$.installments[0].status").isEqualTo("PAID");
        assertThat(send(s, HttpMethod.GET, LOANS, null)).bodyJson().extractingPath("$[0].balance")
                .isEqualTo("9232.77");
    }

    @Test
    void aGivenInstallmentLoanOwesWhatIsOpenAndIsPaidOffAtTheEnd() {
        Session s = newSession("Caio Empréstimo");

        MvcTestResult result = send(s, HttpMethod.POST, LOANS, fixed(s, "350", 3));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.balance").isEqualTo("1050.00");
        assertThat(result).bodyJson().extractingPath("$.totalInterest").isEqualTo("50.00");
        assertThat(result).bodyJson().extractingPath("$.installments[0].principal").isNull();
        assertThat(balanceOf(s, s.bank())).isEqualTo("0.00");

        String loan = json(result, "$.id");
        for (int index = 0; index < 3; index++) {
            pay(s, json(result, "$.installments[" + index + "].entryId"), "350.00");
        }
        MvcTestResult paidOff = send(s, HttpMethod.GET, LOANS + "/" + loan, null);
        assertThat(paidOff).bodyJson().extractingPath("$.status").isEqualTo("PAID_OFF");
        assertThat(paidOff).bodyJson().extractingPath("$.balance").isEqualTo("0.00");
        assertThat(paidOff).bodyJson().extractingPath("$.nextDueDate").isNull();
    }

    @Test
    void cancelingCancelsTheOpenInstallmentsAndTheMoneyThatCameIn() {
        Session s = newSession("Davi Empréstimo");
        String loan = created(s, price(s));
        MvcTestResult before = send(s, HttpMethod.GET, LOANS + "/" + loan, null);
        pay(s, json(before, "$.installments[0].entryId"), "916.23");

        MvcTestResult result = send(s, HttpMethod.POST, LOANS + "/" + loan + "/cancel",
                Map.of("reason", "Quitei no banco"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CANCELED");
        MvcTestResult second = send(s, HttpMethod.GET, "/api/v1/scheduled-entries/"
                + json(before, "$.installments[1].entryId"), null);
        assertThat(second).bodyJson().extractingPath("$.status").isEqualTo("CANCELED");
        assertThat(second).bodyJson().extractingPath("$.cancelReason").isEqualTo("Contrato cancelado: Quitei no banco");
        assertThat(send(s, HttpMethod.GET, "/api/v1/scheduled-entries/" + json(before, "$.installments[0].entryId"),
                null)).bodyJson().extractingPath("$.status").isEqualTo("PAID");
        assertThat(balanceOf(s, s.bank())).isEqualTo("-916.23");
        assertThat(send(s, HttpMethod.POST, LOANS + "/" + loan + "/cancel", Map.of("reason", "De novo")))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void thePreviewDoesNotSaveAnything() {
        Session s = newSession("Eva Empréstimo");

        MvcTestResult result = send(s, HttpMethod.POST, LOANS + "/preview", price(s));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.totalAmount").isEqualTo("10994.73");
        assertThat(result).bodyJson().extractingPath("$.installments[11].amount").isEqualTo("916.20");
        assertThat(send(s, HttpMethod.GET, LOANS, null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
    }

    @Test
    void theContractIsChecked() {
        Session s = newSession("Fabi Empréstimo");
        String card = json(send(s, HttpMethod.POST, Cards.CARDS, Cards.nubank()), "$.accountId");
        Map<String, Object> body = price(s);
        body.put("name", " ");
        body.put("principal", "0");
        body.put("interestRate", null);
        body.put("installmentCount", 0);
        body.put("categoryId", s.salary());
        body.put("accountId", card);

        MvcTestResult result = send(s, HttpMethod.POST, LOANS, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors.name").isEqualTo("Informe o nome.");
        assertThat(result).bodyJson().extractingPath("$.errors.principal").isEqualTo("O valor deve ser maior que zero.");
        assertThat(result).bodyJson().extractingPath("$.errors.interestRate").isEqualTo("Informe a taxa ao mês.");
        assertThat(result).bodyJson().extractingPath("$.errors.installmentCount").isEqualTo("Use de 1 a 480 parcelas.");
        assertThat(result).bodyJson().extractingPath("$.errors.categoryId")
                .isEqualTo("Escolha uma categoria de despesa.");
        assertThat(result).bodyJson().extractingPath("$.errors.accountId")
                .isEqualTo("Escolha uma conta que não seja cartão.");
        Map<String, Object> noAmount = fixed(s, null, 3);
        assertThat(send(s, HttpMethod.POST, LOANS, noAmount)).bodyJson().extractingPath("$.errors.installmentAmount")
                .isEqualTo("Informe o valor da parcela.");
    }

    @Test
    void theMoneyThatCameInFollowsTheContract() {
        Session s = newSession("Gil Empréstimo");
        created(s, price(s));
        String disbursement = json(send(s, HttpMethod.GET,
                "/api/v1/transactions?from=2027-01-01&to=2027-01-31", null), "$.items[0].id");

        MvcTestResult canceled = send(s, HttpMethod.POST, "/api/v1/transactions/" + disbursement + "/cancel",
                Map.of("reason", "Errado"));

        assertThat(canceled).hasStatus(HttpStatus.CONFLICT);
        assertThat(canceled).bodyJson().extractingPath("$.detail")
                .isEqualTo("Este dinheiro veio de um empréstimo. Cancele pelo contrato.");
        Map<String, Object> manual = new HashMap<>();
        manual.put("type", "LOAN_DISBURSEMENT");
        manual.put("accountId", s.bank());
        manual.put("amount", "500");
        manual.put("description", "Dinheiro");
        assertThat(send(s, HttpMethod.POST, "/api/v1/transactions", manual)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anotherSpaceDoesNotSeeTheContract() {
        Session s = newSession("Hugo Empréstimo");
        String loan = created(s, price(s));
        Session other = newSession("Iris Empréstimo");

        assertThat(send(other, HttpMethod.GET, LOANS + "/" + loan, null)).hasStatus(HttpStatus.NOT_FOUND);
    }
}
