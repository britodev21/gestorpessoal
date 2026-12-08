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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Registrar quitação (docs/architecture.md §10.4, RN-11, RN-15, RN-70). */
class SettlementApiTest extends IntegrationTest {

    private static final String ENTRIES = "/api/v1/scheduled-entries";
    private static final String SETTLEMENTS = "/api/v1/settlements";

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession() {
        RegisteredUser user = registerUser("Ana");
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    /** Conta com saldo inicial (RN-03) e o id dela. */
    private String account(Session s, String name, String openingBalance) {
        String id = json(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", name, "type", "BANK")), "$.id");
        assertThat(send(s, HttpMethod.POST, "/api/v1/transactions", opening(id, openingBalance)))
                .hasStatus(HttpStatus.CREATED);
        return id;
    }

    private String create(Session s, String direction, String description, String amount, String category) {
        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES,
                entry(direction, description, amount, today().plusDays(3), categoryIdByName(s.user(), s.tenant(), category)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String payable(Session s, String description, String amount) {
        return create(s, "OUT", description, amount, "Moradia");
    }

    private MvcTestResult settle(Session s, String accountId, List<Map<String, Object>> allocations) {
        return send(s, HttpMethod.POST, SETTLEMENTS, settlement(accountId, allocations));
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
        return json(result, "$.errors['" + field + "']");
    }

    @Test
    void settlesOneEntryFully() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "1500.00");

        MvcTestResult result = settle(s, nubank, List.of(allocation(rent, "1500.00")));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.type")).isEqualTo("EXPENSE");
        assertThat((String) json(result, "$.amount")).isEqualTo("1500.00");
        assertThat((Object) json(result, "$.categoryId")).isNull();
        assertThat((String) json(result, "$.allocations[0].scheduledEntryId")).isEqualTo(rent);
        assertThat((String) json(result, "$.allocations[0].description")).isEqualTo("Aluguel");
        assertThat((String) json(result, "$.allocations[0].amount")).isEqualTo("1500.00");
        assertThat(entryOf(s, rent)).containsEntry("status", "PAID").containsEntry("remainingAmount", "0.00");
        assertThat(balance(s, nubank)).isEqualTo("500.00");

        UUID transactionId = UUID.fromString(json(result, "$.id"));
        assertThat(auditActions(s.tenantId(), transactionId)).containsExactly("CREATE");
        String audited = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(st -> jdbc.queryForObject(
                "select changes -> 'after' -> 'allocations' -> 0 ->> 'scheduledEntryId' from audit_logs "
                        + "where entity_id = ?", String.class, transactionId)));
        assertThat(audited).isEqualTo(rent);
    }

    @Test
    void partialThenRest() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "1500.00");

        assertThat(settle(s, nubank, List.of(allocation(rent, "500.00")))).hasStatus(HttpStatus.CREATED);
        assertThat(entryOf(s, rent)).containsEntry("status", "PARTIALLY_PAID").containsEntry("paidAmount", "500.00")
                .containsEntry("remainingAmount", "1000.00");

        assertThat(settle(s, nubank, List.of(allocation(rent, "1000.00")))).hasStatus(HttpStatus.CREATED);
        assertThat(entryOf(s, rent)).containsEntry("status", "PAID");
    }

    @Test
    void interestAndDiscount() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String bill = payable(s, "Condomínio", "100.00");
        Map<String, Object> withExtras = allocation(bill, "100.00");
        withExtras.put("interestAmount", "5.00");
        withExtras.put("discountAmount", "2.00");

        MvcTestResult result = settle(s, nubank, List.of(withExtras));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(result, "$.amount")).isEqualTo("103.00");
        assertThat((String) json(result, "$.allocations[0].interestAmount")).isEqualTo("5.00");
        assertThat((String) json(result, "$.allocations[0].discountAmount")).isEqualTo("2.00");
        assertThat(entryOf(s, bill)).containsEntry("status", "PAID");

        String other = payable(s, "Água", "100.00");
        Map<String, Object> fullDiscount = allocation(other, "100.00");
        fullDiscount.put("discountAmount", "100.00");
        MvcTestResult refused = settle(s, nubank, List.of(fullDiscount));
        assertThat(refused).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(refused, "allocations[0].discountAmount"))
                .isEqualTo("O desconto deve ser menor que o valor quitado.");
    }

    @Test
    void settlesSeveralEntriesOfTheSameDirection() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "1500.00");
        String water = payable(s, "Água", "80.00");
        String salary = create(s, "IN", "Salário", "5000.00", "Salário");

        MvcTestResult both = settle(s, nubank, List.of(allocation(rent, "1500.00"), allocation(water, "80.00")));
        assertThat(both).hasStatus(HttpStatus.CREATED);
        assertThat((String) json(both, "$.amount")).isEqualTo("1580.00");
        assertThat((List<?>) json(both, "$.allocations")).hasSize(2);

        String gas = payable(s, "Gás", "90.00");
        MvcTestResult mixed = settle(s, nubank, List.of(allocation(gas, "90.00"), allocation(salary, "5000.00")));
        assertThat(mixed).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(mixed, "allocations[1].scheduledEntryId"))
                .isEqualTo("Os lançamentos precisam ser da mesma direção.");
    }

    @Test
    void incomeSettlementIsAnIncome() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "0.00");
        String salary = create(s, "IN", "Salário", "5000.00", "Salário");

        MvcTestResult result = settle(s, nubank, List.of(allocation(salary, "5000.00")));

        assertThat((String) json(result, "$.type")).isEqualTo("INCOME");
        assertThat(balance(s, nubank)).isEqualTo("5000.00");
        assertThat(entryOf(s, salary)).containsEntry("status", "PAID");
    }

    @Test
    void rejectsOverpaymentRepeatedAndClosedEntries() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "100.00");
        String paid = payable(s, "Água", "50.00");
        settle(s, nubank, List.of(allocation(paid, "50.00")));
        String canceled = payable(s, "Gás", "30.00");
        send(s, HttpMethod.POST, ENTRIES + "/" + canceled + "/cancel", Map.of("reason", "não veio"));

        MvcTestResult result = settle(s, nubank, List.of(allocation(rent, "100.01"), allocation(rent, "1.00"),
                allocation(paid, "1.00"), allocation(canceled, "1.00"), allocation(UUID.randomUUID().toString(), "1.00")));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "allocations[0].amount")).isEqualTo("O valor passa do que falta quitar.");
        assertThat(fieldError(result, "allocations[1].scheduledEntryId")).isEqualTo("Lançamento repetido.");
        assertThat(fieldError(result, "allocations[2].scheduledEntryId")).isEqualTo("Este lançamento não está em aberto.");
        assertThat(fieldError(result, "allocations[3].scheduledEntryId")).isEqualTo("Este lançamento não está em aberto.");
        assertThat(fieldError(result, "allocations[4].scheduledEntryId")).isEqualTo("Lançamento não encontrado.");
        assertThat(entryOf(s, rent)).containsEntry("status", "PENDING");
    }

    @Test
    void rejectsEmptyAllocationsArchivedAccountAndFutureDate() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "0.00");
        String rent = payable(s, "Aluguel", "100.00");

        MvcTestResult empty = settle(s, nubank, List.of());
        assertThat(fieldError(empty, "allocations")).isEqualTo("Escolha ao menos um lançamento.");

        Map<String, Object> future = settlement(nubank, List.of(allocation(rent, "100.00")));
        future.put("date", today().plusDays(1).toString());
        assertThat(fieldError(send(s, HttpMethod.POST, SETTLEMENTS, future), "date"))
                .isEqualTo("A data não pode estar no futuro.");

        String old = json(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", "Antiga", "type", "BANK")), "$.id");
        send(s, HttpMethod.POST, "/api/v1/accounts/" + old + "/archive", null);
        assertThat(fieldError(settle(s, old, List.of(allocation(rent, "100.00"))), "accountId"))
                .isEqualTo("Esta conta está arquivada.");
        assertThat(entryOf(s, rent)).containsEntry("status", "PENDING");
    }

    /** Duas quitações ao mesmo tempo no mesmo lançamento nunca passam do valor dele (RN-15). */
    @Test
    void concurrentSettlementsNeverExceedTheAmount() throws Exception {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "100.00");

        // outra requisição já quitou 60 e ainda não terminou
        MvcTestResult result = whileRowIsHeld(s.tenantId(), """
                        with t as (insert into transactions (tenant_id, transaction_type, financial_account_id, amount,
                                       transaction_date, description, created_by)
                                   values (?, 'EXPENSE', ?, 60, current_date, 'Outra aba', ?) returning id),
                             a as (insert into payment_allocations (tenant_id, transaction_id, scheduled_entry_id, amount)
                                   select ?, t.id, ?, 60 from t returning scheduled_entry_id)
                        update scheduled_entries set status = 'PARTIALLY_PAID'
                         where id = (select scheduled_entry_id from a)""",
                new Object[] {s.tenantId(), UUID.fromString(nubank), s.user().id(), s.tenantId(), UUID.fromString(rent)},
                () -> settle(s, nubank, List.of(allocation(rent, "50.00"))));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "allocations[0].amount")).isEqualTo("O valor passa do que falta quitar.");
        assertThat(entryOf(s, rent)).containsEntry("paidAmount", "60.00");
    }

    @Test
    void entryDetailListsItsSettlements() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "2000.00");
        String rent = payable(s, "Aluguel", "1500.00");
        Map<String, Object> partial = allocation(rent, "500.00");
        partial.put("interestAmount", "10.00");
        String transactionId = json(settle(s, nubank, List.of(partial)), "$.id");

        MvcTestResult result = send(s, HttpMethod.GET, ENTRIES + "/" + rent, null);

        assertThat((String) json(result, "$.settlements[0].transactionId")).isEqualTo(transactionId);
        assertThat((String) json(result, "$.settlements[0].accountId")).isEqualTo(nubank);
        assertThat((String) json(result, "$.settlements[0].date")).isEqualTo(today().toString());
        assertThat((String) json(result, "$.settlements[0].amount")).isEqualTo("500.00");
        assertThat((String) json(result, "$.settlements[0].interestAmount")).isEqualTo("10.00");
        assertThat((String) json(result, "$.settlements[0].status")).isEqualTo("POSTED");
    }

    /** Fora da quitação, receita e despesa continuam exigindo categoria (RN-06). */
    @Test
    void regularIncomeStillNeedsCategory() {
        Session s = newSession();
        String nubank = account(s, "Nubank", "0.00");

        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/transactions",
                movement("INCOME", nubank, null, null, "10.00"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(result, "categoryId")).isEqualTo("Escolha a categoria.");
    }
}
