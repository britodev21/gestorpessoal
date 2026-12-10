package tech.brunobrito.gestorpessoal.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;
import static tech.brunobrito.gestorpessoal.support.Movements.opening;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Editar e cancelar movimentações (docs/architecture.md §10.3, RN-01, RN-08, RN-09, RN-70). */
class TransactionChangeTest extends IntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";
    private static final String ACCOUNTS = "/api/v1/accounts";

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    /** Conta com saldo inicial (uma movimentação, RN-03) de hoje: o que for lançado antes é histórico. */
    private String account(Session s, String name, String initialBalance) {
        MvcTestResult result = send(s, HttpMethod.POST, ACCOUNTS, Map.of("name", name, "type", "BANK"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(send(s, HttpMethod.POST, TRANSACTIONS, opening(id, initialBalance))).hasStatus(HttpStatus.CREATED);
        return id;
    }

    private String newCategory(Session s, String name) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/categories",
                Map.of("name", name, "type", "EXPENSE", "color", "#3E7CB1", "icon", "tag"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private String food(Session s) {
        return categoryIdByName(s.user(), s.tenant(), "Alimentação");
    }

    private String post(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, TRANSACTIONS, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private MvcTestResult cancel(Session s, String id, String reason) {
        return send(s, HttpMethod.POST, TRANSACTIONS + "/" + id + "/cancel", reason == null ? Map.of() : Map.of("reason", reason));
    }

    private String balance(Session s, String accountId) {
        return json(send(s, HttpMethod.GET, ACCOUNTS + "/" + accountId, null), "$.balance");
    }

    private String auditField(Session s, UUID entityId, String action, String side, String field) {
        return TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status -> jdbc.queryForObject(
                "select changes -> ? ->> ? from audit_logs where entity_id = ? and action = ?", String.class,
                side, field, entityId, action)));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("America/Campo_Grande"));
    }

    @Test
    void updateReplacesFieldsAndAudits() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank", "100.00");
        String id = post(s, movement("EXPENSE", nubank, null, food(s), "30.00"));

        Map<String, Object> changed = on(movement("EXPENSE", nubank, null, food(s), "45.50"), today().minusDays(1));
        changed.put("description", "Feira");
        MvcTestResult result = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, changed);

        assertThat(result).hasStatus(HttpStatus.OK);
        MvcTestResult read = send(s, HttpMethod.GET, TRANSACTIONS + "/" + id, null);
        assertThat((String) json(read, "$.amount")).isEqualTo("45.50");
        assertThat((String) json(read, "$.date")).isEqualTo(today().minusDays(1).toString());
        assertThat((String) json(read, "$.description")).isEqualTo("Feira");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "UPDATE");
        assertThat(auditField(s, UUID.fromString(id), "UPDATE", "before", "amount")).isEqualTo("30.00");
        assertThat(auditField(s, UUID.fromString(id), "UPDATE", "after", "amount")).isEqualTo("45.50");
        // a data nova é anterior ao saldo inicial da conta (hoje): a movimentação vira histórico (RN-03)
        assertThat(balance(s, nubank)).isEqualTo("100.00");
    }

    @Test
    void expenseBecomesTransfer() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank", "100.00");
        String wallet = account(s, "Carteira", "0.00");
        String savings = account(s, "Poupança", "0.00");
        String id = post(s, movement("EXPENSE", nubank, null, food(s), "30.00"));

        MvcTestResult withCategory = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("TRANSFER", nubank, savings, food(s), "30.00"));
        assertThat(withCategory).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(withCategory, "$.errors.categoryId")).isEqualTo("Transferências não têm categoria.");

        MvcTestResult result = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("TRANSFER", nubank, savings, null, "30.00"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.type")).isEqualTo("TRANSFER");
        assertThat((Object) json(result, "$.categoryId")).isNull();
        assertThat(balance(s, nubank)).isEqualTo("70.00");
        assertThat(balance(s, wallet)).isEqualTo("0.00");
        assertThat(balance(s, savings)).isEqualTo("30.00");
    }

    @Test
    void archivedCategoryCanStayButNotBeChosen() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank", "100.00");
        String pets = newCategory(s, "Pets");
        String other = newCategory(s, "Bichos");
        String id = post(s, movement("EXPENSE", nubank, null, pets, "30.00"));
        send(s, HttpMethod.POST, "/api/v1/categories/" + pets + "/archive", null);
        send(s, HttpMethod.POST, "/api/v1/categories/" + other + "/archive", null);

        Map<String, Object> keep = movement("EXPENSE", nubank, null, pets, "30.00");
        keep.put("description", "Ração");
        assertThat(send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, keep)).hasStatus(HttpStatus.OK);

        MvcTestResult switched = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("EXPENSE", nubank, null, other, "30.00"));
        assertThat(switched).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(switched, "$.errors.categoryId")).isEqualTo("Esta categoria está arquivada.");
    }

    @Test
    void cancelRemovesFromBalanceAndAudits() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank", "100.00");
        String id = post(s, movement("EXPENSE", nubank, null, food(s), "30.00"));
        assertThat(balance(s, nubank)).isEqualTo("70.00");

        MvcTestResult result = cancel(s, id, "  lançado em dobro ");

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.status")).isEqualTo("CANCELED");
        assertThat((String) json(result, "$.cancelReason")).isEqualTo("lançado em dobro");
        assertThat((Object) json(result, "$.canceledAt")).isNotNull();
        assertThat(balance(s, nubank)).isEqualTo("100.00");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "CANCEL");
        assertThat(auditField(s, UUID.fromString(id), "CANCEL", "after", "cancelReason")).isEqualTo("lançado em dobro");
        String canceledBy = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status -> jdbc.queryForObject(
                "select canceled_by::text from transactions where id = ?", String.class, UUID.fromString(id))));
        assertThat(canceledBy).isEqualTo(s.user().id().toString());
    }

    @Test
    void cancelNeedsReason() {
        Session s = newSession("Ana");
        String id = post(s, movement("EXPENSE", account(s, "Nubank", "0.00"), null, food(s), "30.00"));

        for (String reason : new String[] {"   ", null}) {
            MvcTestResult result = cancel(s, id, reason);
            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) json(result, "$.errors.reason")).isEqualTo("Informe o motivo.");
        }
    }

    @Test
    void canceledCannotBeEditedOrCanceledAgain() {
        Session s = newSession("Ana");
        String nubank = account(s, "Nubank", "0.00");
        String id = post(s, movement("EXPENSE", nubank, null, food(s), "30.00"));
        assertThat(cancel(s, id, "errado")).hasStatus(HttpStatus.OK);

        MvcTestResult edit = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + id, movement("EXPENSE", nubank, null, food(s), "1.00"));
        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Movimentação cancelada");
        assertThat((String) json(edit, "$.detail")).isEqualTo("Uma movimentação cancelada não pode ser alterada.");

        MvcTestResult again = cancel(s, id, "de novo");
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(again, "$.title")).isEqualTo("Movimentação cancelada");
        assertThat((String) json(again, "$.detail")).isEqualTo("Esta movimentação já foi cancelada.");
    }

    @Test
    void archivedAccountLocksItsTransactions() {
        Session s = newSession("Ana");
        String wallet = account(s, "Carteira", "0.00");
        post(s, movement("INCOME", wallet, null, categoryIdByName(s.user(), s.tenant(), "Salário"), "10.00"));
        String expense = post(s, movement("EXPENSE", wallet, null, food(s), "10.00"));
        assertThat(send(s, HttpMethod.POST, ACCOUNTS + "/" + wallet + "/archive", null)).hasStatus(HttpStatus.OK);

        Map<String, Object> changed = movement("EXPENSE", wallet, null, food(s), "10.00");
        changed.put("description", "Outra descrição");
        MvcTestResult edit = send(s, HttpMethod.PUT, TRANSACTIONS + "/" + expense, changed);
        MvcTestResult canceled = cancel(s, expense, "errado");

        for (MvcTestResult result : new MvcTestResult[] {edit, canceled}) {
            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(result, "$.title")).isEqualTo("Conta arquivada");
            assertThat((String) json(result, "$.detail")).isEqualTo("Reative a conta para alterar as movimentações dela.");
        }
        assertThat(balance(s, wallet)).isEqualTo("0.00");
    }

    @Test
    void otherTenantGets404OnChange() {
        Session ana = newSession("Ana");
        Session bia = newSession("Bia");
        String id = post(ana, movement("EXPENSE", account(ana, "Nubank", "0.00"), null, food(ana), "30.00"));

        MvcTestResult edit = send(bia, HttpMethod.PUT, TRANSACTIONS + "/" + id,
                movement("EXPENSE", account(bia, "Nubank", "0.00"), null, food(bia), "1.00"));
        MvcTestResult canceled = cancel(bia, id, "não é meu");

        assertThat(edit).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(canceled).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void concurrentCancelWaitsAndSecondIsRejected() throws Exception {
        Session s = newSession("Ana");
        String id = post(s, movement("EXPENSE", account(s, "Nubank", "0.00"), null, food(s), "30.00"));

        // outra aba já cancelou e ainda não terminou
        MvcTestResult result = whileRowIsHeld(s.tenantId(),
                "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ?, "
                        + "cancel_reason = 'outra aba' where id = ?",
                new Object[] {s.user().id(), UUID.fromString(id)},
                () -> cancel(s, id, "esta aba"));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Movimentação cancelada");
        String reason = TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status -> jdbc.queryForObject(
                "select cancel_reason from transactions where id = ?", String.class, UUID.fromString(id))));
        assertThat(reason).isEqualTo("outra aba");
    }
}
