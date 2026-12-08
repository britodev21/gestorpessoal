package tech.brunobrito.gestorpessoal.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Restrições e isolamento da tabela transactions (docs/database.md §3.4 e §4). */
class TransactionsTableTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String UNIQUE_VIOLATION = "23505";

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private void execInTenant(UUID tenant, String sql, Object... args) {
        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status -> jdbc.update(sql, args)));
    }

    private UUID account(UUID tenant, String name) {
        return inTenant(tenant, "insert into financial_accounts (tenant_id, name, account_type) values (?, ?, 'BANK') "
                + "returning id", tenant, name);
    }

    private UUID expenseCategory(UUID tenant, String name) {
        return inTenant(tenant, "insert into categories (tenant_id, name, category_type, color, icon) "
                + "values (?, ?, 'EXPENSE', '#D0644A', 'utensils') returning id", tenant, name);
    }

    /** Insere uma movimentação no contexto de {@code context}, com {@code rowTenant} na linha. */
    private UUID insert(UUID context, UUID rowTenant, String type, UUID account, UUID destination, UUID category,
                        String amount, UUID createdBy) {
        return inTenant(context, "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                        + "destination_account_id, category_id, amount, transaction_date, description, created_by) "
                        + "values (?, ?, ?, ?, ?, ?::numeric, current_date, 'Teste', ?) returning id",
                rowTenant, type, account, destination, category, amount, createdBy);
    }

    private record Setup(UUID tenant, UUID user, UUID account, UUID other, UUID category) {
    }

    private Setup setup() {
        UUID tenant = newTenant();
        return new Setup(tenant, newUser(), account(tenant, "Nubank"), account(tenant, "Carteira"),
                expenseCategory(tenant, "Mercado"));
    }

    private UUID expense(Setup s) {
        return insert(s.tenant(), s.tenant(), "EXPENSE", s.account(), null, s.category(), "10.00", s.user());
    }

    @Test
    void transferShapeIsEnforced() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "TRANSFER", s.account(), null, null, "10.00", s.user()));
        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "INCOME", s.account(), s.other(), null, "10.00", s.user()));
        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "TRANSFER", s.account(), s.other(), s.category(), "10.00", s.user()));
        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "TRANSFER", s.account(), s.account(), null, "10.00", s.user()));
        insert(s.tenant(), s.tenant(), "TRANSFER", s.account(), s.other(), null, "10.00", s.user());
    }

    @Test
    void amountMustBePositive() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "EXPENSE", s.account(), null, s.category(), "0", s.user()));
    }

    /** O saldo inicial pode ser zero ou negativo (RN-03, RN-04). */
    @Test
    void openingBalanceAcceptsZeroAndNegative() {
        Setup s = setup();

        insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.account(), null, null, "0.00", s.user());
        insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.other(), null, null, "-10.00", s.user());
    }

    @Test
    void openingBalanceHasNoCategoryNorPaymentMethod() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.account(), null, s.category(), "10.00", s.user()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into transactions (tenant_id, "
                        + "transaction_type, financial_account_id, amount, transaction_date, description, payment_method, "
                        + "created_by) values (?, 'OPENING_BALANCE', ?, 10, current_date, 'Saldo inicial', 'PIX', ?) "
                        + "returning id", s.tenant(), s.account(), s.user()));
    }

    /** No máximo um saldo inicial não cancelado por conta; cancelado, outro pode entrar. */
    @Test
    void oneOpeningBalancePerAccount() {
        Setup s = setup();
        UUID first = insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.account(), null, null, "10.00", s.user());

        assertSqlState(UNIQUE_VIOLATION, () ->
                insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.account(), null, null, "20.00", s.user()));

        execInTenant(s.tenant(), "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ?, "
                + "cancel_reason = 'errado' where id = ?", s.user(), first);
        insert(s.tenant(), s.tenant(), "OPENING_BALANCE", s.account(), null, null, "20.00", s.user());
    }

    @Test
    void defaultsApply() {
        Setup s = setup();
        UUID id = expense(s);

        String status = TenantContextHolder.callInTenant(s.tenant(), () -> tx.execute(st -> jdbc.queryForObject(
                "select status from transactions where id = ?", String.class, id)));

        assertThat(status).isEqualTo("POSTED");
    }

    @Test
    void canceledNeedsDateAuthorAndReason() {
        Setup s = setup();
        UUID id = expense(s);

        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update transactions set status = 'CANCELED', canceled_by = ?, cancel_reason = 'x' where id = ?",
                s.user(), id));
        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ? where id = ?",
                s.user(), id));
        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update transactions set status = 'CANCELED', canceled_at = now(), cancel_reason = 'x' where id = ?",
                id));
        execInTenant(s.tenant(), "update transactions set status = 'CANCELED', canceled_at = now(), canceled_by = ?, "
                + "cancel_reason = 'x' where id = ?", s.user(), id);
    }

    @Test
    void accountOfAnotherTenantIsRejected() {
        Setup a = setup();
        Setup b = setup();

        assertSqlState(FOREIGN_KEY_VIOLATION, () ->
                insert(a.tenant(), a.tenant(), "EXPENSE", b.account(), null, a.category(), "10.00", a.user()));
        assertSqlState(FOREIGN_KEY_VIOLATION, () ->
                insert(a.tenant(), a.tenant(), "EXPENSE", a.account(), null, b.category(), "10.00", a.user()));
        assertSqlState(FOREIGN_KEY_VIOLATION, () ->
                insert(a.tenant(), a.tenant(), "TRANSFER", a.account(), b.account(), null, "10.00", a.user()));
    }

    @Test
    void tenantSeesOnlyItsOwnTransactions() {
        Setup a = setup();
        Setup b = setup();
        expense(a);
        expense(b);

        Long visible = TenantContextHolder.callInTenant(a.tenant(), () -> tx.execute(st ->
                jdbc.queryForObject("select count(*) from transactions", Long.class)));

        assertThat(visible).isEqualTo(1L);
    }

    @Test
    void insertingIntoAnotherTenantIsRejected() {
        Setup a = setup();
        Setup b = setup();

        assertSqlState(INSUFFICIENT_PRIVILEGE, () ->
                insert(a.tenant(), b.tenant(), "EXPENSE", b.account(), null, b.category(), "10.00", b.user()));
    }

    @Test
    void referencedAccountAndCategoryCannotBeDeleted() {
        Setup s = setup();
        expense(s);

        assertSqlState(FOREIGN_KEY_VIOLATION, () ->
                execInTenant(s.tenant(), "delete from financial_accounts where id = ?", s.account()));
        assertSqlState(FOREIGN_KEY_VIOLATION, () ->
                execInTenant(s.tenant(), "delete from categories where id = ?", s.category()));
    }

    @Test
    void appCannotDeleteTransactions() {
        Setup s = setup();
        UUID id = expense(s);

        assertSqlState(INSUFFICIENT_PRIVILEGE, () ->
                execInTenant(s.tenant(), "delete from transactions where id = ?", id));
    }
}
