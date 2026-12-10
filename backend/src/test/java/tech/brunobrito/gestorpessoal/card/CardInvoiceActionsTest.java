package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Encargo numa fatura escolhida (RN-114) e saldo levado para a fatura seguinte (RN-115, RN-116). */
class CardInvoiceActionsTest extends CardScenario {

    private static final LocalDate FEB_05 = LocalDate.parse("2027-02-05");

    private MvcTestResult charge(Session s, String month, String description, String amount, String categoryId) {
        Map<String, Object> body = new HashMap<>();
        body.put("description", description);
        body.put("amount", amount);
        body.put("categoryId", categoryId);
        return send(s, HttpMethod.POST, CARDS + "/" + s.card() + "/invoices/" + month + "/charges", body);
    }

    private MvcTestResult carryOver(Session s, String month, String interest, String iof) {
        Map<String, Object> body = new HashMap<>();
        body.put("interest", interest);
        body.put("iof", iof);
        return send(s, HttpMethod.POST, CARDS + "/" + s.card() + "/invoices/" + month + "/carry-over", body);
    }

    private void atFebruaryFifth() {
        clock.set(Instant.parse("2027-02-05T15:00:00Z"));
    }

    @Test
    void aChargeGoesToTheChosenInvoice() {
        Session s = newSession("Ana Encargo");
        bought(s, "100", JAN_15);

        MvcTestResult result = charge(s, "2027-03", "Anuidade", "40", s.taxes());

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.month").isEqualTo("2027-03");
        assertThat(result).bodyJson().extractingPath("$.totalAmount").isEqualTo("40.00");
        assertThat(result).bodyJson().extractingPath("$.items[0].kind").isEqualTo("CHARGE");
        assertThat(result).bodyJson().extractingPath("$.items[0].description").isEqualTo("Anuidade");
        assertThat(invoiceTotal(s, "2027-02")).isEqualTo("100.00");
        String chargeId = json(result, "$.items[0].transactionId");
        MvcTestResult transaction = send(s, HttpMethod.GET, TRANSACTIONS + "/" + chargeId, null);
        assertThat(transaction).bodyJson().extractingPath("$.type").isEqualTo("EXPENSE");
        assertThat(transaction).bodyJson().extractingPath("$.categoryId").isEqualTo(s.taxes());
        assertThat(transaction).bodyJson().extractingPath("$.invoices").isEqualTo(List.of("2027-03"));
    }

    @Test
    void aChargeIsCheckedAndNeverGoesToAPaidInvoice() {
        atFebruaryFifth();
        Session s = newSession("Bia Encargo");
        bought(s, "100", JAN_15);
        pay(s, "2027-02", "100.00", FEB_05);

        MvcTestResult paid = charge(s, "2027-02", "IOF", "3", s.taxes());
        MvcTestResult invalid = charge(s, "2027-03", " ", "0", s.food() == null ? null : "nao-e-uuid");

        assertThat(paid).hasStatus(HttpStatus.CONFLICT);
        assertThat(paid).bodyJson().extractingPath("$.detail")
                .isEqualTo("A fatura de fevereiro/2027 já está paga. Lance o encargo em outra fatura.");
        assertThat(invalid).hasStatus(HttpStatus.BAD_REQUEST);
        MvcTestResult noDescription = charge(s, "2027-03", " ", "5", s.taxes());
        assertThat(fieldError(noDescription, "description")).isEqualTo("Informe a descrição.");
        assertThat(fieldError(charge(s, "2027-03", "IOF", "0", s.taxes()), "amount"))
                .isEqualTo("O valor deve ser maior que zero.");
    }

    @Test
    void theRemainingGoesToTheNextInvoiceWithInterestAndIof() {
        atFebruaryFifth();
        Session s = newSession("Caio Rotativo");
        bought(s, "300", JAN_15);
        pay(s, "2027-02", "100.00", FEB_05);

        MvcTestResult result = carryOver(s, "2027-02", "12.50", "1.20");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.totalAmount").isEqualTo("100.00");
        assertThat(result).bodyJson().extractingPath("$.remainingAmount").isEqualTo("0.00");
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("PAID");
        MvcTestResult march = invoice(s, "2027-03");
        assertThat(march).bodyJson().extractingPath("$.totalAmount").isEqualTo("213.70");
        assertThat(march).bodyJson().extractingPath("$.items[*].description")
                .isEqualTo(List.of("Saldo da fatura de fevereiro/2027", "IOF do rotativo", "Juros do rotativo"));
        assertThat(march).bodyJson().extractingPath("$.items[*].kind")
                .isEqualTo(List.of("CARRYOVER", "CHARGE", "CHARGE"));
        assertThat(send(s, HttpMethod.GET, ENTRIES + "/" + json(result, "$.entryId"), null)).bodyJson()
                .extractingPath("$.status").isEqualTo("PAID");
    }

    @Test
    void onlyAClosedInvoiceWithABalanceIsCarriedOver() {
        atFebruaryFifth();
        Session s = newSession("Davi Rotativo");
        bought(s, "100", JAN_15);
        bought(s, "50", FEB_05);
        pay(s, "2027-02", "100.00", FEB_05);

        MvcTestResult open = carryOver(s, "2027-03", null, null);
        MvcTestResult nothing = carryOver(s, "2027-02", null, null);

        assertThat(open).hasStatus(HttpStatus.CONFLICT);
        assertThat(open).bodyJson().extractingPath("$.detail")
                .isEqualTo("A fatura de março/2027 ainda está aberta: o saldo só é levado depois do fechamento.");
        assertThat(nothing).hasStatus(HttpStatus.CONFLICT);
        assertThat(nothing).bodyJson().extractingPath("$.detail")
                .isEqualTo("A fatura de fevereiro/2027 não tem saldo para levar.");
    }

    @Test
    void aCreditIsCarriedOverToo() {
        atFebruaryFifth();
        Session s = newSession("Eva Crédito");
        String purchase = bought(s, "120", JAN_15);
        pay(s, "2027-02", "120.00", FEB_05);
        refund(s, purchase, "120", FEB_05);
        clock.set(Instant.parse("2027-03-05T15:00:00Z"));
        s = new Session(loginAgain(s.user()), s.tenant(), s.card(), s.cardAccount(), s.bank(), s.food(), s.taxes());

        MvcTestResult result = carryOver(s, "2027-03", null, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.totalAmount").isEqualTo("0.00");
        assertThat(invoiceTotal(s, "2027-04")).isEqualTo("-120.00");
        assertThat(invoice(s, "2027-04")).bodyJson().extractingPath("$.credit").isEqualTo("120.00");
    }
}
