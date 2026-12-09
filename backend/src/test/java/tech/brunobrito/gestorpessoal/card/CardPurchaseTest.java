package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.card;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;
import static tech.brunobrito.gestorpessoal.support.Cards.purchase;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Compra no cartão, à vista e parcelada, nas faturas, e o lançamento a pagar da fatura (docs/architecture.md §10.6,
 * RN-91 a RN-95, RN-97 na compra). Hoje é 15/01/2027; o cartão fecha dia 3 e vence dia 10.
 */
class CardPurchaseTest extends IntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";
    private static final String ENTRIES = "/api/v1/scheduled-entries";
    private static final LocalDate JAN_15 = LocalDate.parse("2027-01-15");

    /** Usuário com o cartão Nubank, a conta "Banco" e a categoria "Alimentação". */
    private record Session(RegisteredUser user, String tenant, String card, String cardAccount, String bank,
                           String food) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        MvcTestResult card = call(HttpMethod.POST, CARDS, user, tenant, nubank());
        assertThat(card).hasStatus(HttpStatus.CREATED);
        MvcTestResult bank = call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Banco", "type", "BANK"));
        assertThat(bank).hasStatus(HttpStatus.CREATED);
        return new Session(user, tenant, json(card, "$.id"), json(card, "$.accountId"), json(bank, "$.id"),
                categoryIdByName(user, tenant, "Alimentação"));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private MvcTestResult buy(Session s, String amount, LocalDate date, Integer installments) {
        return send(s, HttpMethod.POST, TRANSACTIONS, purchase(s.cardAccount(), s.food(), amount, date,
                installments));
    }

    private String bought(Session s, String amount, LocalDate date, Integer installments) {
        MvcTestResult result = buy(s, amount, date, installments);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult invoice(Session s, String month) {
        return send(s, HttpMethod.GET, CARDS + "/" + s.card() + "/invoices/" + month, null);
    }

    private MvcTestResult entryOf(Session s, String month) {
        return send(s, HttpMethod.GET, ENTRIES + "/" + json(invoice(s, month), "$.entryId"), null);
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors['" + field + "']");
    }

    @Test
    void singlePurchaseGoesToNextInvoice() {
        Session s = newSession("Ana");

        MvcTestResult result = buy(s, "120", JAN_15, null);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.paymentMethod")).isEqualTo("CREDIT_CARD");
        assertThat((Integer) json(result, "$.installmentCount")).isEqualTo(1);
        assertThat((String) json(result, "$.creditCardId")).isEqualTo(s.card());
        assertThat((List<String>) json(result, "$.invoices")).containsExactly("2027-02");

        MvcTestResult february = invoice(s, "2027-02");
        assertThat(february).hasStatus(HttpStatus.OK);
        assertThat((String) json(february, "$.totalAmount")).isEqualTo("120.00");
        assertThat((String) json(february, "$.closingDate")).isEqualTo("2027-02-03");
        assertThat((String) json(february, "$.status")).isEqualTo("OPEN");
        assertThat((String) json(february, "$.items[0].description")).isEqualTo("Mercado");
        assertThat((Integer) json(february, "$.items[0].installmentCount")).isEqualTo(1);

        MvcTestResult entry = entryOf(s, "2027-02");
        assertThat((String) json(entry, "$.description")).isEqualTo("Fatura Nubank — fevereiro/2027");
        assertThat((String) json(entry, "$.sourceType")).isEqualTo("INVOICE");
        assertThat((String) json(entry, "$.direction")).isEqualTo("OUT");
        assertThat((String) json(entry, "$.amount")).isEqualTo("120.00");
        assertThat((String) json(entry, "$.dueDate")).isEqualTo("2027-02-10");
        assertThat((Object) json(entry, "$.categoryId")).isNull();
        assertThat((String) json(entry, "$.creditCardId")).isEqualTo(s.card());
        assertThat((String) json(entry, "$.invoiceId")).isNotNull();

        assertThat((String) json(send(s, HttpMethod.GET, "/api/v1/accounts/" + s.cardAccount(), null), "$.balance"))
                .isEqualTo("-120.00");
        MvcTestResult card = send(s, HttpMethod.GET, CARDS + "/" + s.card(), null);
        assertThat((String) json(card, "$.available")).isEqualTo("4880.00");
        assertThat((String) json(card, "$.currentInvoice.totalAmount")).isEqualTo("120.00");
        assertThat((List<String>) json(card, "$.invoices[*].month")).containsExactly("2027-02");

        MvcTestResult listed = send(s, HttpMethod.GET, TRANSACTIONS, null);
        assertThat((List<String>) json(listed, "$.items[0].invoices")).containsExactly("2027-02");
        String id = json(result, "$.id");
        String audited = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status -> jdbc.queryForObject(
                "select changes -> 'after' ->> 'invoices' from audit_logs where entity_id = ?", String.class,
                UUID.fromString(id))));
        assertThat(audited).contains("2027-02");
    }

    @Test
    void installmentsSpreadWithCentsOnFirst() {
        Session s = newSession("Ana");

        MvcTestResult result = buy(s, "1000", JAN_15, 3);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((Integer) json(result, "$.installmentCount")).isEqualTo(3);
        assertThat((List<String>) json(result, "$.invoices")).containsExactly("2027-02", "2027-03", "2027-04");
        assertThat((String) json(invoice(s, "2027-02"), "$.totalAmount")).isEqualTo("333.34");
        assertThat((String) json(invoice(s, "2027-03"), "$.totalAmount")).isEqualTo("333.33");
        assertThat((String) json(invoice(s, "2027-04"), "$.totalAmount")).isEqualTo("333.33");
        assertThat((String) json(entryOf(s, "2027-04"), "$.dueDate")).isEqualTo("2027-04-10");

        MvcTestResult march = invoice(s, "2027-03");
        assertThat((Integer) json(march, "$.items[0].installmentNumber")).isEqualTo(2);
        assertThat((Integer) json(march, "$.items[0].installmentCount")).isEqualTo(3);
        assertThat((String) json(march, "$.items[0].categoryId")).isEqualTo(s.food());
        assertThat((String) json(march, "$.items[0].date")).isEqualTo("2027-01-15");
        assertThat((Boolean) json(march, "$.items[0].canceled")).isFalse();

        assertThat((String) json(send(s, HttpMethod.GET, "/api/v1/accounts/" + s.cardAccount(), null), "$.balance"))
                .isEqualTo("-1000.00");
        assertThat((List<Object>) json(send(s, HttpMethod.GET, "/api/v1/installment-plans", null), "$")).isEmpty();
    }

    @Test
    void purchaseOnClosingDayGoesToNextInvoice() {
        clock.set(Instant.parse("2027-02-05T15:00:00Z"));
        Session s = newSession("Ana");

        bought(s, "50", LocalDate.parse("2027-02-03"), null);
        bought(s, "30", LocalDate.parse("2027-02-02"), null);

        assertThat((String) json(invoice(s, "2027-03"), "$.totalAmount")).isEqualTo("50.00");
        assertThat((String) json(invoice(s, "2027-02"), "$.totalAmount")).isEqualTo("30.00");
        assertThat((String) json(invoice(s, "2027-02"), "$.status")).isEqualTo("CLOSED");
    }

    @Test
    void secondPurchaseRaisesTheSameEntry() {
        Session s = newSession("Ana");
        bought(s, "120", JAN_15, null);
        String entryId = json(invoice(s, "2027-02"), "$.entryId");

        bought(s, "80.50", LocalDate.parse("2027-01-10"), null);

        assertThat((String) json(invoice(s, "2027-02"), "$.entryId")).isEqualTo(entryId);
        assertThat((String) json(entryOf(s, "2027-02"), "$.amount")).isEqualTo("200.50");
        assertThat((List<Object>) json(invoice(s, "2027-02"), "$.items")).hasSize(2);
    }

    @Test
    void purchaseIntoPaidInvoiceIsRefused() {
        Session s = newSession("Ana");
        bought(s, "120", JAN_15, null);
        String entryId = json(invoice(s, "2027-02"), "$.entryId");
        assertThat(send(s, HttpMethod.POST, "/api/v1/settlements",
                settlement(s.bank(), List.of(allocation(entryId, "120"))))).hasStatus(HttpStatus.CREATED);

        MvcTestResult result = buy(s, "10", LocalDate.parse("2027-01-14"), null);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "date"))
                .isEqualTo("Esta compra cairia na fatura de fevereiro/2027, que já está paga.");
        assertThat((String) json(invoice(s, "2027-02"), "$.totalAmount")).isEqualTo("120.00");
        // a compra parcelada cuja 1ª parcela cairia na fatura paga também é recusada, sem gravar nada
        assertThat(buy(s, "300", LocalDate.parse("2027-01-14"), 3)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(invoice(s, "2027-03")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void overLimitIsAccepted() {
        Session s = newSession("Ana");

        bought(s, "6000", JAN_15, null);

        assertThat((String) json(send(s, HttpMethod.GET, CARDS + "/" + s.card(), null), "$.available"))
                .isEqualTo("-1000.00");
    }

    /** Os dias novos valem só para as faturas criadas depois (decisão 80). */
    @Test
    void changingDaysKeepsExistingInvoices() {
        clock.set(Instant.parse("2027-02-06T15:00:00Z"));
        Session s = newSession("Ana");
        bought(s, "100", LocalDate.parse("2027-01-20"), null);
        assertThat(send(s, HttpMethod.PUT, CARDS + "/" + s.card(), card("Nubank", "MASTERCARD", "5000", 10, 17)))
                .hasStatus(HttpStatus.OK);

        bought(s, "40", LocalDate.parse("2027-01-25"), null);
        bought(s, "7", LocalDate.parse("2027-02-05"), null);

        MvcTestResult february = invoice(s, "2027-02");
        assertThat((String) json(february, "$.totalAmount")).isEqualTo("140.00");
        assertThat((String) json(february, "$.closingDate")).isEqualTo("2027-02-03");
        assertThat((String) json(february, "$.dueDate")).isEqualTo("2027-02-10");
        MvcTestResult march = invoice(s, "2027-03");
        assertThat((String) json(march, "$.totalAmount")).isEqualTo("7.00");
        assertThat((String) json(march, "$.closingDate")).isEqualTo("2027-03-10");
        assertThat((String) json(march, "$.dueDate")).isEqualTo("2027-03-17");
    }

    @Test
    void renamingCardRenamesInvoiceEntries() {
        Session s = newSession("Ana");
        bought(s, "100", JAN_15, null);

        send(s, HttpMethod.PUT, CARDS + "/" + s.card(), card("Roxinho", "MASTERCARD", "5000", 3, 10));

        assertThat((String) json(entryOf(s, "2027-02"), "$.description")).isEqualTo("Fatura Roxinho — fevereiro/2027");
    }

    @Test
    void concurrentPurchasesShareOneInvoice() throws Exception {
        Session s = newSession("Ana");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<MvcTestResult>> runs = List.of(
                    pool.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return buy(s, "100", JAN_15, null);
                    }),
                    pool.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return buy(s, "50", JAN_15, 2);
                    }));
            start.countDown();
            for (Future<MvcTestResult> run : runs) {
                assertThat(run.get(20, TimeUnit.SECONDS)).hasStatus(HttpStatus.CREATED);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat((String) json(invoice(s, "2027-02"), "$.totalAmount")).isEqualTo("125.00");
        assertThat((String) json(entryOf(s, "2027-02"), "$.amount")).isEqualTo("125.00");
        assertThat((String) json(invoice(s, "2027-03"), "$.totalAmount")).isEqualTo("25.00");
    }

    @Test
    void editingPurchaseChangesOnlyDescriptionCategoryNotes() {
        Session s = newSession("Ana");
        String id = bought(s, "300", JAN_15, 3);
        String home = categoryIdByName(s.user(), s.tenant(), "Moradia");

        Map<String, Object> changed = purchase(s.cardAccount(), home, "300", JAN_15, 3);
        changed.put("description", "Cama");
        changed.put("notes", "Loja do centro");
        MvcTestResult ok = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, changed);
        assertThat(ok).hasStatus(HttpStatus.OK);
        assertThat((String) json(invoice(s, "2027-03"), "$.items[0].description")).isEqualTo("Cama");
        assertThat((String) json(invoice(s, "2027-03"), "$.items[0].categoryId")).isEqualTo(home);

        MvcTestResult wrong = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                purchase(s.bank(), s.food(), "301", LocalDate.parse("2027-01-14"), 2));
        assertThat(wrong).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(wrong, "accountId")).isEqualTo("A conta da compra não muda.");
        assertThat(fieldError(wrong, "amount")).isEqualTo("O valor da compra não muda. Cancele e lance de novo.");
        assertThat(fieldError(wrong, "date")).isEqualTo("A data da compra não muda. Cancele e lance de novo.");
        assertThat(fieldError(wrong, "installmentCount")).isEqualTo("As parcelas não mudam. Cancele e lance de novo.");

        Map<String, Object> income = purchase(s.cardAccount(), categoryIdByName(s.user(), s.tenant(), "Salário"),
                "300", JAN_15, 3);
        income.put("type", "INCOME");
        assertThat(fieldError(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, income), "type"))
                .isEqualTo("O tipo da compra não muda.");
    }

    @Test
    void cardAccountRefusesIncomeTransferAndOpening() {
        Session s = newSession("Ana");

        MvcTestResult income = send(s, HttpMethod.POST, TRANSACTIONS, movement("INCOME", s.cardAccount(), null,
                categoryIdByName(s.user(), s.tenant(), "Salário"), "10"));
        assertThat(fieldError(income, "accountId")).isEqualTo("Receitas não usam conta de cartão.");
        MvcTestResult open = send(s, HttpMethod.POST, TRANSACTIONS, opening(s.cardAccount(), "-100"));
        assertThat(fieldError(open, "accountId")).isEqualTo("Cartão não tem saldo inicial.");
        MvcTestResult in = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", s.bank(), s.cardAccount(),
                null, "10"));
        assertThat(fieldError(in, "destinationAccountId"))
                .isEqualTo("Transferências não usam cartão. Para pagar a fatura, use \"Pagar fatura\".");
        MvcTestResult out = send(s, HttpMethod.POST, TRANSACTIONS, movement("TRANSFER", s.cardAccount(), s.bank(),
                null, "10"));
        assertThat(fieldError(out, "accountId"))
                .isEqualTo("Transferências não usam cartão. Para pagar a fatura, use \"Pagar fatura\".");
    }

    @Test
    void installmentRulesAndPaymentMethod() {
        Session s = newSession("Ana");

        Map<String, Object> onBank = purchase(s.bank(), s.food(), "300", JAN_15, 3);
        assertThat(fieldError(send(s, HttpMethod.POST, TRANSACTIONS, onBank), "installmentCount"))
                .isEqualTo("Parcelas só em compras no cartão.");
        assertThat(fieldError(buy(s, "300", JAN_15, 0), "installmentCount")).isEqualTo("Use de 1 a 48 parcelas.");
        assertThat(fieldError(buy(s, "300", JAN_15, 49), "installmentCount")).isEqualTo("Use de 1 a 48 parcelas.");
        assertThat(fieldError(buy(s, "0.05", JAN_15, 10), "amount")).isEqualTo("Cada parcela ficaria abaixo de R$ 0,01.");
        Map<String, Object> pix = purchase(s.cardAccount(), s.food(), "10", JAN_15, null);
        pix.put("paymentMethod", "PIX");
        assertThat(fieldError(send(s, HttpMethod.POST, TRANSACTIONS, pix), "paymentMethod"))
                .isEqualTo("Na compra no cartão, o meio de pagamento é o cartão.");
        bought(s, "0.48", JAN_15, 48);
    }

    @Test
    void expenseDoesNotMoveToCard() {
        Session s = newSession("Ana");
        MvcTestResult expense = send(s, HttpMethod.POST, TRANSACTIONS, movement("EXPENSE", s.bank(), null, s.food(),
                "10"));
        String id = json(expense, "$.id");

        MvcTestResult moved = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, movement("EXPENSE", s.cardAccount(),
                null, s.food(), "10"));

        assertThat(moved).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(moved, "accountId")).isEqualTo("Para lançar no cartão, registre uma nova despesa.");
    }

    @Test
    void cardIsNotAPlannedAccount() {
        Session s = newSession("Ana");
        Map<String, Object> body = entry("OUT", "Aluguel", "100", LocalDate.parse("2027-02-10"), s.food());
        body.put("accountId", s.cardAccount());

        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "accountId")).isEqualTo("Lançamentos previstos não usam conta de cartão.");
    }
}
