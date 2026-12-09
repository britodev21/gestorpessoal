package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;
import static tech.brunobrito.gestorpessoal.support.Cards.purchase;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Pagar a fatura (RN-96), cancelar compras (RN-97, RN-98) e a situação da fatura ao longo do tempo (RN-99), em
 * docs/architecture.md §10.6. Hoje é 15/01/2027; o cartão fecha dia 3 e vence dia 10, então as compras de hoje caem
 * na fatura de fevereiro (fecha 03/02, vence 10/02).
 */
class CardPaymentTest extends IntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";
    private static final String ENTRIES = "/api/v1/scheduled-entries";
    private static final String SETTLEMENTS = "/api/v1/settlements";
    private static final LocalDate JAN_15 = LocalDate.parse("2027-01-15");

    private record Session(RegisteredUser user, String tenant, String card, String cardAccount, String bank,
                           String food) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    @BeforeEach
    void fixClock() {
        at("2027-01-15");
    }

    /** Muda o relógio para as 11:00 do dia em Campo Grande. */
    private void at(String day) {
        clock.set(Instant.parse(day + "T15:00:00Z"));
    }

    /** Muda o relógio e entra de novo: o token de acesso vence com o tempo. */
    private Session at(Session s, String day) {
        at(day);
        return new Session(loginAgain(s.user()), s.tenant(), s.card(), s.cardAccount(), s.bank(), s.food());
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        MvcTestResult card = call(HttpMethod.POST, CARDS, user, tenant, nubank());
        MvcTestResult bank = call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Banco", "type", "BANK"));
        return new Session(user, tenant, json(card, "$.id"), json(card, "$.accountId"), json(bank, "$.id"),
                categoryIdByName(user, tenant, "Alimentação"));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String bought(Session s, String amount, Integer installments) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, purchase(s.cardAccount(), s.food(), amount,
                JAN_15, installments));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult invoice(Session s, String month) {
        return send(s, HttpMethod.GET, CARDS + "/" + s.card() + "/invoices/" + month, null);
    }

    private String entryId(Session s) {
        return json(invoice(s, "2027-02"), "$.entryId");
    }

    private MvcTestResult invoiceEntry(Session s) {
        return send(s, HttpMethod.GET, ENTRIES + "/" + entryId(s), null);
    }

    private String status(Session s) {
        return json(invoice(s, "2027-02"), "$.status");
    }

    private String pay(Session s, String amount) {
        MvcTestResult result = send(s, HttpMethod.POST, SETTLEMENTS,
                settlement(s.bank(), List.of(allocation(entryId(s), amount))));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult cancel(Session s, String transactionId, String reason) {
        return send(s, HttpMethod.POST, TRANSACTIONS + "/" + transactionId + "/cancel", Map.of("reason", reason));
    }

    private String balance(Session s, String accountId) {
        return json(send(s, HttpMethod.GET, "/api/v1/accounts/" + accountId, null), "$.balance");
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors['" + field + "']");
    }

    @Test
    void payingInvoiceIsATransfer() {
        Session s = newSession("Ana");
        bought(s, "200", null);
        bought(s, "100", null);

        MvcTestResult paid = send(s, HttpMethod.POST, SETTLEMENTS,
                settlement(s.bank(), List.of(allocation(entryId(s), "300"))));

        assertThat(paid).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(paid, "$.type")).isEqualTo("TRANSFER");
        assertThat((String) json(paid, "$.accountId")).isEqualTo(s.bank());
        assertThat((String) json(paid, "$.destinationAccountId")).isEqualTo(s.cardAccount());
        assertThat((Object) json(paid, "$.categoryId")).isNull();
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("PAID");
        assertThat(balance(s, s.cardAccount())).isEqualTo("0.00");
        assertThat(balance(s, s.bank())).isEqualTo("-300.00");
        assertThat((String) json(send(s, HttpMethod.GET, CARDS + "/" + s.card(), null), "$.available"))
                .isEqualTo("5000.00");
        MvcTestResult month = send(s, HttpMethod.GET, TRANSACTIONS + "?from=2027-01-01&to=2027-01-31", null);
        assertThat((String) json(month, "$.totals.expense")).isEqualTo("300.00");

        // a quitação da fatura muda a descrição, mas não o destino
        String id = json(paid, "$.id");
        Map<String, Object> edit = Map.of("type", "TRANSFER", "accountId", s.bank(), "destinationAccountId",
                s.cardAccount(), "amount", "300", "date", "2027-01-15", "description", "Fatura de fevereiro");
        assertThat(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, edit)).hasStatus(HttpStatus.OK);
        Map<String, Object> moved = Map.of("type", "TRANSFER", "accountId", s.bank(), "destinationAccountId",
                json(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", "Poupança", "type", "BANK")), "$.id"),
                "amount", "300", "date", "2027-01-15", "description", "Fatura");
        assertThat(fieldError(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, moved), "destinationAccountId"))
                .isEqualTo("A conta de destino da quitação não muda.");
    }

    @Test
    void partialPaymentThenCancelReopens() {
        Session s = newSession("Ana");
        bought(s, "300", null);
        String payment = pay(s, "100");

        s = at(s, "2027-02-05");
        assertThat(status(s)).isEqualTo("PARTIALLY_PAID");
        assertThat((String) json(invoice(s, "2027-02"), "$.remainingAmount")).isEqualTo("200.00");
        s = at(s, "2027-02-11");
        assertThat(status(s)).isEqualTo("OVERDUE");

        assertThat(cancel(s, payment, "Estornado pelo banco")).hasStatus(HttpStatus.OK);

        assertThat(status(s)).isEqualTo("OVERDUE");
        assertThat((String) json(invoice(s, "2027-02"), "$.paidAmount")).isEqualTo("0.00");
        s = at(s, "2027-02-05");
        assertThat(status(s)).isEqualTo("CLOSED");
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("PENDING");
    }

    @Test
    void invoiceSettlementRules() {
        Session s = newSession("Ana");
        bought(s, "300", null);
        MvcTestResult rent = send(s, HttpMethod.POST, ENTRIES, entry("OUT", "Aluguel", "100",
                LocalDate.parse("2027-02-10"), categoryIdByName(s.user(), s.tenant(), "Moradia")));
        String rentId = json(rent, "$.id");

        MvcTestResult mixed = send(s, HttpMethod.POST, SETTLEMENTS, settlement(s.bank(),
                List.of(allocation(entryId(s), "300"), allocation(rentId, "100"))));
        assertThat(mixed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(mixed, "allocations[0].scheduledEntryId"))
                .isEqualTo("A fatura é paga sozinha, sem outros lançamentos.");

        Map<String, Object> extras = allocation(entryId(s), "300");
        extras.put("interestAmount", "5");
        extras.put("discountAmount", "1");
        MvcTestResult withExtras = send(s, HttpMethod.POST, SETTLEMENTS, settlement(s.bank(), List.of(extras)));
        assertThat(fieldError(withExtras, "allocations[0].interestAmount"))
                .isEqualTo("A fatura não tem juros aqui. Lance juros e multa como uma despesa.");
        assertThat(fieldError(withExtras, "allocations[0].discountAmount")).isEqualTo("A fatura não tem desconto.");

        MvcTestResult fromCard = send(s, HttpMethod.POST, SETTLEMENTS, settlement(s.cardAccount(),
                List.of(allocation(rentId, "100"))));
        assertThat(fieldError(fromCard, "accountId")).isEqualTo("Escolha uma conta que não seja cartão.");
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("PENDING");
    }

    @Test
    void invoiceEntryIsNotEditedOrCanceled() {
        Session s = newSession("Ana");
        bought(s, "300", null);

        MvcTestResult edit = send(s, HttpMethod.PUT, ENTRIES + "/" + entryId(s), entry("OUT", "Fatura", "10",
                LocalDate.parse("2027-02-10"), s.food()));
        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Lançamento de fatura");
        assertThat((String) json(edit, "$.detail")).isEqualTo(
                "O lançamento da fatura acompanha as compras do cartão e não é editado nem cancelado à mão.");
        MvcTestResult canceled = send(s, HttpMethod.POST, ENTRIES + "/" + entryId(s) + "/cancel",
                Map.of("reason", "Não quero"));
        assertThat(canceled).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(invoiceEntry(s), "$.amount")).isEqualTo("300.00");
    }

    @Test
    void cancelKeepsInvoiceAtOrAbovePaid() {
        Session s = newSession("Ana");
        String big = bought(s, "200", null);
        String small = bought(s, "100", null);
        pay(s, "200");

        assertThat(cancel(s, small, "Devolvi")).hasStatus(HttpStatus.OK);

        assertThat((String) json(invoiceEntry(s), "$.amount")).isEqualTo("200.00");
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("PAID");
        assertThat((String) json(invoice(s, "2027-02"), "$.totalAmount")).isEqualTo("200.00");

        MvcTestResult refused = cancel(s, big, "Devolvi");
        assertThat(refused).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(refused, "$.title")).isEqualTo("Fatura já paga");
        assertThat((String) json(refused, "$.detail")).isEqualTo(
                "Cancelar esta compra deixaria a fatura de fevereiro/2027 abaixo do que já foi pago nela.");
        assertThat((String) json(send(s, HttpMethod.GET, TRANSACTIONS + "/" + big, null), "$.status"))
                .isEqualTo("POSTED");
    }

    @Test
    void cancelingInstallmentPurchase() {
        Session s = newSession("Ana");
        String id = bought(s, "300", 3);

        assertThat(cancel(s, id, "Devolvi")).hasStatus(HttpStatus.OK);

        Map<String, Object> plan = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status ->
                jdbc.queryForMap("select status, cancel_reason from installment_plans where transaction_id = ?",
                        UUID.fromString(id))));
        assertThat(plan).containsEntry("status", "CANCELED").containsEntry("cancel_reason", "Compra cancelada: Devolvi");
        MvcTestResult march = invoice(s, "2027-03");
        assertThat((String) json(march, "$.totalAmount")).isEqualTo("0.00");
        assertThat((Boolean) json(march, "$.items[0].canceled")).isTrue();
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("CANCELED");
        assertThat((String) json(invoiceEntry(s), "$.cancelReason")).isEqualTo("Fatura sem lançamentos");
        assertThat(balance(s, s.cardAccount())).isEqualTo("0.00");
        MvcTestResult canceled = send(s, HttpMethod.GET, TRANSACTIONS + "/" + id, null);
        assertThat((List<String>) json(canceled, "$.invoices")).containsExactly("2027-02", "2027-03", "2027-04");
    }

    @Test
    void zeroTotalCancelsAndNewPurchaseReopens() {
        Session s = newSession("Ana");
        String first = bought(s, "120", null);
        String entryId = entryId(s);
        cancel(s, first, "Errei");
        assertThat((String) json(invoiceEntry(s), "$.status")).isEqualTo("CANCELED");

        bought(s, "50", null);

        MvcTestResult reopened = invoiceEntry(s);
        assertThat((String) json(reopened, "$.id")).isEqualTo(entryId);
        assertThat((String) json(reopened, "$.status")).isEqualTo("PENDING");
        assertThat((String) json(reopened, "$.amount")).isEqualTo("50.00");
        assertThat((Object) json(reopened, "$.canceledAt")).isNull();
        assertThat((Object) json(reopened, "$.cancelReason")).isNull();
    }

    @Test
    void statusLifecycle() {
        Session s = newSession("Ana");
        bought(s, "300", null);
        assertThat(status(s)).isEqualTo("OPEN");

        s = at(s, "2027-02-03");
        assertThat(status(s)).isEqualTo("CLOSED");
        pay(s, "100");
        assertThat(status(s)).isEqualTo("PARTIALLY_PAID");
        s = at(s, "2027-02-11");
        assertThat(status(s)).isEqualTo("OVERDUE");
        pay(s, "200");
        assertThat(status(s)).isEqualTo("PAID");
        assertThat((String) json(invoice(s, "2027-02"), "$.remainingAmount")).isEqualTo("0.00");
    }
}
