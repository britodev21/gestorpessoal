package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Estorno de compra no cartão (RN-110 a RN-113, docs/architecture.md §10.12). */
class CardRefundTest extends CardScenario {

    private String balanceOf(Session s, String accountId) {
        MvcTestResult accounts = send(s, HttpMethod.GET, "/api/v1/accounts", null);
        List<String> balances = json(accounts, "$[?(@.id == '" + accountId + "')].balance");
        return balances.getFirst();
    }

    @Test
    void aRefundTakesTheMoneyOffTheInvoiceTheCardDebtAndTheCategory() {
        Session s = newSession("Ana Estorno");
        String purchase = bought(s, "120", JAN_15);

        MvcTestResult result = refund(s, purchase, "20", LocalDate.parse("2027-01-15"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.type").isEqualTo("REFUND");
        assertThat(result).bodyJson().extractingPath("$.amount").isEqualTo("20.00");
        assertThat(result).bodyJson().extractingPath("$.categoryId").isEqualTo(s.food());
        assertThat(result).bodyJson().extractingPath("$.accountId").isEqualTo(s.cardAccount());
        assertThat(result).bodyJson().extractingPath("$.refundedTransactionId").isEqualTo(purchase);
        assertThat(result).bodyJson().extractingPath("$.description").isEqualTo("Estorno: Mercado");
        assertThat(invoiceTotal(s, "2027-02")).isEqualTo("100.00");
        assertThat(invoice(s, "2027-02")).bodyJson().extractingPath("$.byCategory[0].categoryId").isEqualTo(s.food());
        assertThat(invoice(s, "2027-02")).bodyJson().extractingPath("$.byCategory[0].amount").isEqualTo("100.00");
        assertThat(invoice(s, "2027-02")).bodyJson().extractingPath("$.items[*].kind")
                .isEqualTo(List.of("REFUND", "PURCHASE"));
        assertThat(send(s, HttpMethod.GET, TRANSACTIONS + "/" + purchase, null)).bodyJson()
                .extractingPath("$.refundedAmount").isEqualTo("20.00");
        assertThat(balanceOf(s, s.cardAccount())).isEqualTo("-100.00");
        assertThat(send(s, HttpMethod.GET, TRANSACTIONS + "?from=2027-01-01&to=2027-01-31", null)).bodyJson()
                .extractingPath("$.totals.expense").isEqualTo("100.00");
    }

    @Test
    void refundsAddUpToThePurchaseAtMost() {
        Session s = newSession("Bia Estorno");
        String purchase = bought(s, "120", JAN_15);

        assertThat(refund(s, purchase, "50", JAN_15)).hasStatus(HttpStatus.CREATED);
        assertThat(refund(s, purchase, "70", JAN_15)).hasStatus(HttpStatus.CREATED);
        MvcTestResult tooMuch = refund(s, purchase, "0.01", JAN_15);

        assertThat(tooMuch).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(tooMuch, "amount")).isEqualTo("O estorno passa do valor da compra que falta estornar (R$ 0,00).");
        assertThat(invoiceTotal(s, "2027-02")).isEqualTo("0.00");
    }

    @Test
    void theAmountAndTheDateAreChecked() {
        Session s = newSession("Caio Estorno");
        String purchase = bought(s, "120", JAN_15);

        assertThat(fieldError(refund(s, purchase, "0", JAN_15), "amount")).isNotBlank();
        assertThat(fieldError(refund(s, purchase, "10", LocalDate.parse("2027-01-14")), "date"))
                .isEqualTo("O estorno não pode ser antes da compra.");
        assertThat(fieldError(refund(s, purchase, "10", LocalDate.parse("2027-01-16")), "date"))
                .isEqualTo("A data não pode estar no futuro.");
    }

    @Test
    void onlyActiveCardPurchasesAreRefunded() {
        Session s = newSession("Davi Estorno");
        Map<String, Object> bankExpense = new HashMap<>();
        bankExpense.put("type", "EXPENSE");
        bankExpense.put("accountId", s.bank());
        bankExpense.put("categoryId", s.food());
        bankExpense.put("amount", "40");
        bankExpense.put("date", JAN_15.toString());
        bankExpense.put("description", "Feira");
        bankExpense.put("paymentMethod", "PIX");
        String expense = json(send(s, HttpMethod.POST, TRANSACTIONS, bankExpense), "$.id");
        String canceled = bought(s, "30", JAN_15);
        send(s, HttpMethod.POST, TRANSACTIONS + "/" + canceled + "/cancel", Map.of("reason", "Errado"));

        MvcTestResult notCard = refund(s, expense, "10", JAN_15);
        MvcTestResult notActive = refund(s, canceled, "10", JAN_15);

        assertThat(notCard).hasStatus(HttpStatus.CONFLICT);
        assertThat(notCard).bodyJson().extractingPath("$.detail")
                .isEqualTo("Só compras no cartão de crédito podem ser estornadas.");
        assertThat(notActive).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aRefundAfterTheInvoiceWasPaidGoesToTheNextUnpaidOneAndCanLeaveACredit() {
        clock.set(java.time.Instant.parse("2027-02-05T15:00:00Z"));
        Session s = newSession("Eva Estorno");
        String purchase = bought(s, "120", JAN_15);
        pay(s, "2027-02", "120.00", LocalDate.parse("2027-02-05"));

        MvcTestResult result = refund(s, purchase, "120", LocalDate.parse("2027-02-01"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(invoiceTotal(s, "2027-02")).isEqualTo("120.00");
        assertThat(invoiceTotal(s, "2027-03")).isEqualTo("-120.00");
        assertThat(invoice(s, "2027-03")).bodyJson().extractingPath("$.credit").isEqualTo("120.00");
        assertThat(invoice(s, "2027-03")).bodyJson().extractingPath("$.remainingAmount").isEqualTo("0.00");
    }

    @Test
    void cancelingTheRefundPutsTheMoneyBackAndThePurchaseWaitsForItsRefunds() {
        Session s = newSession("Fabi Estorno");
        String purchase = bought(s, "120", JAN_15);
        String refund = json(refund(s, purchase, "20", JAN_15), "$.id");

        MvcTestResult blocked = send(s, HttpMethod.POST, TRANSACTIONS + "/" + purchase + "/cancel",
                Map.of("reason", "Devolvi tudo"));
        assertThat(blocked).hasStatus(HttpStatus.CONFLICT);
        assertThat(blocked).bodyJson().extractingPath("$.detail")
                .isEqualTo("Esta compra tem estornos. Cancele os estornos antes de cancelar a compra.");

        assertThat(send(s, HttpMethod.POST, TRANSACTIONS + "/" + refund + "/cancel", Map.of("reason", "Errado")))
                .hasStatus(HttpStatus.OK);
        assertThat(invoiceTotal(s, "2027-02")).isEqualTo("120.00");
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS + "/" + purchase + "/cancel", Map.of("reason", "Devolvi")))
                .hasStatus(HttpStatus.OK);
    }

    @Test
    void aRefundOnlyChangesItsDescriptionAndNotes() {
        Session s = newSession("Gil Estorno");
        String purchase = bought(s, "120", JAN_15);
        String refund = json(refund(s, purchase, "20", JAN_15), "$.id");
        Map<String, Object> body = new HashMap<>();
        body.put("type", "REFUND");
        body.put("accountId", s.cardAccount());
        body.put("categoryId", s.food());
        body.put("amount", "25");
        body.put("date", JAN_15.toString());
        body.put("description", "Estorno da compra");

        MvcTestResult changed = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + refund, body);

        assertThat(changed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(changed, "amount")).isEqualTo("O valor do estorno não muda. Cancele e estorne de novo.");
        body.put("amount", "20");
        assertThat(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + refund, body)).hasStatus(HttpStatus.OK);
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, body)).hasStatus(HttpStatus.BAD_REQUEST);
    }
}
