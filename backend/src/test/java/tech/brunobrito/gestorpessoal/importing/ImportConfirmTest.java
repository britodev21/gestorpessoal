package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;
import static tech.brunobrito.gestorpessoal.support.Entries.allocation;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Entries.settlement;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Revisão das linhas, confirmação (RN-56, RN-57), repetidas (RN-54, RN-55) e a movimentação importada (RN-59) em
 * docs/architecture.md §10.9. Hoje é 10/12/2026.
 */
class ImportConfirmTest extends ImportScenario {

    private static final String TRANSACTIONS = "/api/v1/transactions";

    private String rowId(Session s, String batch, int index) {
        return json(send(s, HttpMethod.GET, IMPORTS + "/" + batch, null), "$.rows[" + index + "].id");
    }

    private MvcTestResult edit(Session s, String batch, int index, Map<String, Object> body) {
        return send(s, HttpMethod.PATCH, IMPORTS + "/" + batch + "/rows/" + rowId(s, batch, index), body);
    }

    private static Map<String, Object> as(String type, String key, String value) {
        Map<String, Object> body = new HashMap<>();
        body.put("rowType", type);
        if (key != null) {
            body.put(key, value);
        }
        return body;
    }

    private MvcTestResult confirm(Session s, String batch) {
        return send(s, HttpMethod.POST, IMPORTS + "/" + batch + "/confirm", null);
    }

    private String transactionOf(MvcTestResult confirmed, int index) {
        return json(confirmed, "$.rows[" + index + "].transactionId");
    }

    private MvcTestResult transaction(Session s, String id) {
        return send(s, HttpMethod.GET, TRANSACTIONS + "/" + id, null);
    }

    private int transactionCount(Session s) {
        return json(send(s, HttpMethod.GET, TRANSACTIONS + "?from=2026-11-01&to=2026-12-31", null), "$.totalItems");
    }

    @Test
    void confirmsIncomeAndExpenseWithTheirFingerprints() {
        Session s = newSession("Ana Confirma");
        String batch = ready(s, "08/12/2026;Mercado Bom Preço;-312,45", "05/12/2026;Freela;800,00");

        MvcTestResult confirmed = confirm(s, batch);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        assertThat(confirmed).bodyJson().extractingPath("$.status").isEqualTo("CONFIRMED");
        assertThat(confirmed).bodyJson().extractingPath("$.importedRows").isEqualTo(2);
        assertThat(confirmed).bodyJson().extractingPath("$.confirmedAt").isNotNull();
        assertThat(confirmed).bodyJson().extractingPath("$.rows[0].status").isEqualTo("IMPORTED");
        MvcTestResult expense = transaction(s, transactionOf(confirmed, 0));
        assertThat(expense).bodyJson().extractingPath("$.type").isEqualTo("EXPENSE");
        assertThat(expense).bodyJson().extractingPath("$.amount").isEqualTo("312.45");
        assertThat(expense).bodyJson().extractingPath("$.date").isEqualTo("2026-12-08");
        assertThat(expense).bodyJson().extractingPath("$.description").isEqualTo("Mercado Bom Preço");
        assertThat(expense).bodyJson().extractingPath("$.accountId").isEqualTo(s.bank());
        assertThat(expense).bodyJson().extractingPath("$.categoryId")
                .isEqualTo(categoryIdByName(s.user(), s.tenant(), "Outras despesas"));
        assertThat(expense).bodyJson().extractingPath("$.imported").isEqualTo(true);
        assertThat(transaction(s, transactionOf(confirmed, 1))).bodyJson().extractingPath("$.type").isEqualTo("INCOME");
        assertThat(send(s, HttpMethod.GET, "/api/v1/accounts/" + s.bank(), null)).bodyJson()
                .extractingPath("$.balance").isEqualTo("487.55");
    }

    @Test
    void transfersGoOutToAndComeInFromTheOtherAccount() {
        Session s = newSession("Bia Confirma");
        String batch = ready(s, "08/12/2026;Pix para carteira;-100,00", "09/12/2026;Da carteira;50,00");
        edit(s, batch, 0, as("TRANSFER", "counterpartAccountId", s.wallet()));
        edit(s, batch, 1, as("TRANSFER", "counterpartAccountId", s.wallet()));

        MvcTestResult confirmed = confirm(s, batch);

        MvcTestResult out = transaction(s, transactionOf(confirmed, 0));
        assertThat(out).bodyJson().extractingPath("$.type").isEqualTo("TRANSFER");
        assertThat(out).bodyJson().extractingPath("$.accountId").isEqualTo(s.bank());
        assertThat(out).bodyJson().extractingPath("$.destinationAccountId").isEqualTo(s.wallet());
        MvcTestResult in = transaction(s, transactionOf(confirmed, 1));
        assertThat(in).bodyJson().extractingPath("$.accountId").isEqualTo(s.wallet());
        assertThat(in).bodyJson().extractingPath("$.destinationAccountId").isEqualTo(s.bank());
    }

    @Test
    void settlesPartiallyAndTurnsTheExcessIntoInterest() {
        Session s = newSession("Caio Confirma");
        String home = categoryIdByName(s.user(), s.tenant(), "Moradia");
        String power = json(send(s, HttpMethod.POST, "/api/v1/scheduled-entries",
                entry("OUT", "Luz", "200.00", LocalDate.parse("2026-12-08"), home)), "$.id");
        String internet = json(send(s, HttpMethod.POST, "/api/v1/scheduled-entries",
                entry("OUT", "Internet", "100.00", LocalDate.parse("2026-12-09"), home)), "$.id");
        String batch = ready(s, "08/12/2026;Conta de luz;-150,00", "09/12/2026;Internet com multa;-110,00");
        edit(s, batch, 0, as("SETTLEMENT", "scheduledEntryId", power));
        edit(s, batch, 1, as("SETTLEMENT", "scheduledEntryId", internet));

        MvcTestResult confirmed = confirm(s, batch);

        assertThat(confirmed).hasStatus(HttpStatus.OK);
        MvcTestResult powerNow = send(s, HttpMethod.GET, "/api/v1/scheduled-entries/" + power, null);
        assertThat(powerNow).bodyJson().extractingPath("$.paidAmount").isEqualTo("150.00");
        assertThat(powerNow).bodyJson().extractingPath("$.remainingAmount").isEqualTo("50.00");
        assertThat(send(s, HttpMethod.GET, "/api/v1/scheduled-entries/" + internet, null)).bodyJson()
                .extractingPath("$.status").isEqualTo("PAID");
        MvcTestResult paid = transaction(s, transactionOf(confirmed, 1));
        assertThat(paid).bodyJson().extractingPath("$.amount").isEqualTo("110.00");
        assertThat(paid).bodyJson().extractingPath("$.allocations[0].interestAmount").isEqualTo("10.00");
        assertThat(paid).bodyJson().extractingPath("$.imported").isEqualTo(true);
    }

    @Test
    void anIncompleteOrStaleRowRefusesTheWholeConfirmation() {
        Session s = newSession("Davi Confirma");
        String home = categoryIdByName(s.user(), s.tenant(), "Moradia");
        String power = json(send(s, HttpMethod.POST, "/api/v1/scheduled-entries",
                entry("OUT", "Luz", "200.00", LocalDate.parse("2026-12-08"), home)), "$.id");
        String batch = ready(s, "08/12/2026;Mercado;-30,00", "08/12/2026;Pix;-100,00", "08/12/2026;Luz;-200,00");
        edit(s, batch, 1, as("TRANSFER", null, null));
        edit(s, batch, 2, as("SETTLEMENT", "scheduledEntryId", power));
        send(s, HttpMethod.POST, "/api/v1/settlements", settlement(s.wallet(), List.of(allocation(power, "200.00"))));
        int before = transactionCount(s);

        MvcTestResult refused = confirm(s, batch);

        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(refused).bodyJson().extractingPath("$.errors['rows[3]']")
                .isEqualTo("Escolha a outra conta da transferência.");
        assertThat(refused).bodyJson().extractingPath("$.errors['rows[4]']")
                .isEqualTo("O lançamento previsto já foi quitado ou cancelado.");
        assertThat(transactionCount(s)).isEqualTo(before);
        assertThat(send(s, HttpMethod.GET, IMPORTS + "/" + batch, null)).bodyJson().extractingPath("$.status")
                .isEqualTo("READY");
    }

    @Test
    void aRowAnotherImportBroughtInMeanwhileRefusesTheConfirmation() {
        Session s = newSession("Flor Confirma");
        String first = ready(s, "08/12/2026;Café;-5,00");
        String second = ready(s, "08/12/2026;Café;-5,00", "09/12/2026;Padaria;-7,00");
        assertThat(confirm(s, first)).hasStatus(HttpStatus.OK);
        int before = transactionCount(s);

        MvcTestResult refused = confirm(s, second);

        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(refused).bodyJson().extractingPath("$.errors['rows[2]']")
                .isEqualTo("Outra importação já trouxe esta linha. Marque \"Ignorar\".");
        assertThat(transactionCount(s)).isEqualTo(before);

        edit(s, second, 0, Map.of("ignored", true));
        assertThat(confirm(s, second)).hasStatus(HttpStatus.OK);
        assertThat(transactionCount(s)).isEqualTo(before + 1);
    }

    @Test
    void theSameLinesInAnotherFileComeAsAlreadyImported() {
        Session s = newSession("Eva Confirma");
        confirm(s, ready(s, "08/12/2026;Café;-5,00", "08/12/2026;Café;-5,00"));

        String again = ready(s, "08/12/2026;Café;-5,00", "08/12/2026;Café;-5,00", "08/12/2026;Café;-5,00",
                "09/12/2026;Padaria;-7,00");
        MvcTestResult result = send(s, HttpMethod.GET, IMPORTS + "/" + again, null);

        assertThat(result).bodyJson().extractingPath("$.rows[*].status")
                .isEqualTo(List.of("DUPLICATE", "DUPLICATE", "IGNORED", "VALID"));
        assertThat(result).bodyJson().extractingPath("$.duplicateRows").isEqualTo(2);
    }

    @Test
    void theOtherEndOfATransferIsAPossibleDuplicate() {
        Session s = newSession("Fábio Confirma");
        String batch = ready(s, "08/12/2026;Pix para carteira;-100,00");
        edit(s, batch, 0, as("TRANSFER", "counterpartAccountId", s.wallet()));
        confirm(s, batch);

        String wallet = json(upload(s, s.wallet(), "carteira.csv", csv("Data;Histórico;Valor",
                "08/12/2026;Pix recebido;100,00")), "$.id");
        MvcTestResult mapped = map(s, wallet, mapping(0, 1, 2));

        assertThat(mapped).bodyJson().extractingPath("$.rows[0].status").isEqualTo("IGNORED");
        assertThat(mapped).bodyJson().extractingPath("$.rows[0].possibleDuplicate").isEqualTo(true);
    }

    @Test
    void anImportedTransactionKeepsItsIdentityAndItsFingerprintAfterCanceled() {
        Session s = newSession("Gil Confirma");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        String id = transactionOf(confirm(s, ready(s, "08/12/2026;Mercado;-30,00")), 0);
        Map<String, Object> body = on(movement("EXPENSE", s.bank(), null, food, "30.00"), LocalDate.parse("2026-12-08"));
        body.put("description", "Mercado do bairro");

        assertThat(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, body)).hasStatus(HttpStatus.OK);
        body.put("amount", "31.00");
        body.put("date", "2026-12-07");
        body.put("accountId", s.wallet());
        MvcTestResult changed = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, body);
        assertThat(changed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(changed).bodyJson().extractingPath("$.errors.amount")
                .isEqualTo("Veio de um extrato: o valor não muda.");
        assertThat(changed).bodyJson().extractingPath("$.errors.date").isEqualTo("Veio de um extrato: a data não muda.");
        assertThat(changed).bodyJson().extractingPath("$.errors.accountId")
                .isEqualTo("Veio de um extrato: a conta não muda.");

        send(s, HttpMethod.POST, TRANSACTIONS + "/" + id + "/cancel", Map.of("reason", "Lançado errado"));
        String again = ready(s, "08/12/2026;Mercado;-30,00", "09/12/2026;Outra;-1,00");
        assertThat(send(s, HttpMethod.GET, IMPORTS + "/" + again, null)).bodyJson().extractingPath("$.rows[0].status")
                .isEqualTo("DUPLICATE");
    }

    @Test
    void editsTheRowWithinWhatItsTypeAllows() {
        Session s = newSession("Hugo Confirma");
        String salary = categoryIdByName(s.user(), s.tenant(), "Salário");
        String card = json(send(s, HttpMethod.POST, CARDS, nubank()), "$.accountId");
        String rent = json(send(s, HttpMethod.POST, "/api/v1/scheduled-entries", entry("IN", "Aluguel recebido",
                "900.00", LocalDate.parse("2026-12-05"), salary)), "$.id");
        String batch = ready(s, "08/12/2026;Mercado;-30,00");

        assertThat(edit(s, batch, 0, as("INCOME", null, null))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.rowType").isEqualTo("Uma saída não pode ser receita.");
        assertThat(edit(s, batch, 0, as("EXPENSE", "categoryId", salary))).bodyJson()
                .extractingPath("$.errors.categoryId").isEqualTo("Escolha uma categoria de despesa ativa.");
        assertThat(edit(s, batch, 0, as("TRANSFER", "counterpartAccountId", s.bank()))).bodyJson()
                .extractingPath("$.errors.counterpartAccountId").isEqualTo("Escolha uma conta diferente da do extrato.");
        assertThat(edit(s, batch, 0, as("TRANSFER", "counterpartAccountId", card))).bodyJson()
                .extractingPath("$.errors.counterpartAccountId")
                .isEqualTo("Transferência para cartão não entra aqui. Para pagar a fatura, escolha Quitação.");
        assertThat(edit(s, batch, 0, as("SETTLEMENT", "scheduledEntryId", rent))).bodyJson()
                .extractingPath("$.errors.scheduledEntryId").isEqualTo("Escolha um lançamento a pagar em aberto.");

        MvcTestResult renamed = edit(s, batch, 0, Map.of("description", "Mercado do bairro", "ignored", true));
        assertThat(renamed).hasStatus(HttpStatus.OK);
        assertThat(renamed).bodyJson().extractingPath("$.rows[0].description").isEqualTo("Mercado do bairro");
        assertThat(renamed).bodyJson().extractingPath("$.rows[0].status").isEqualTo("IGNORED");
        assertThat(renamed).bodyJson().extractingPath("$.rows[0].rowType").isEqualTo("EXPENSE");
        assertThat(edit(s, batch, 0, Map.of("ignored", false))).bodyJson().extractingPath("$.rows[0].status")
                .isEqualTo("VALID");
    }

    @Test
    void appliesTheTypeAndCategoryToRowsWithTheSameDescription() {
        Session s = newSession("Iara Confirma");
        String transport = categoryIdByName(s.user(), s.tenant(), "Transporte");
        String batch = ready(s, "08/12/2026;Uber *Trip;-20,00", "09/12/2026;UBER *TRIP;-25,00",
                "09/12/2026;Padaria;-7,00", "09/12/2026;Uber *Trip;30,00");
        Map<String, Object> body = as("EXPENSE", "categoryId", transport);
        body.put("applyToSimilar", true);

        MvcTestResult result = edit(s, batch, 0, body);

        assertThat(result).bodyJson().extractingPath("$.rows[0].categoryId").isEqualTo(transport);
        assertThat(result).bodyJson().extractingPath("$.rows[1].categoryId").isEqualTo(transport);
        assertThat(result).bodyJson().extractingPath("$.rows[2].categoryId")
                .isEqualTo(categoryIdByName(s.user(), s.tenant(), "Outras despesas"));
        assertThat(result).bodyJson().extractingPath("$.rows[3].rowType").isEqualTo("INCOME");
    }

    @Test
    void aClosedBatchNoLongerChanges() {
        Session s = newSession("João Confirma");
        String batch = ready(s, "08/12/2026;Mercado;-30,00");
        confirm(s, batch);

        assertThat(confirm(s, batch)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.title")
                .isEqualTo("Importação encerrada");
        assertThat(map(s, batch, mapping(0, 1, 2))).hasStatus(HttpStatus.CONFLICT);
        assertThat(edit(s, batch, 0, Map.of("ignored", true))).hasStatus(HttpStatus.CONFLICT);
        assertThat(send(s, HttpMethod.POST, IMPORTS + "/" + batch + "/cancel", null)).hasStatus(HttpStatus.CONFLICT);
        String unmapped = uploaded(s, "Data;Histórico;Valor", "09/12/2026;Padaria;-7,00");
        assertThat(confirm(s, unmapped)).hasStatus(HttpStatus.CONFLICT).bodyJson().extractingPath("$.title")
                .isEqualTo("Colunas não escolhidas");
    }
}
