package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Restrições, permissões e isolamento de scheduled_entries e payment_allocations (docs/database.md §3.4, §4, §5). */
class ScheduleTablesTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private void execInTenant(UUID tenant, String sql, Object... args) {
        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status -> jdbc.update(sql, args)));
    }

    private record Setup(UUID tenant, UUID user, UUID account, UUID category) {
    }

    private Setup setup() {
        UUID tenant = newTenant();
        UUID account = inTenant(tenant, "insert into financial_accounts (tenant_id, name, account_type) "
                + "values (?, 'Nubank', 'BANK') returning id", tenant);
        UUID category = inTenant(tenant, "insert into categories (tenant_id, name, category_type, color, icon) "
                + "values (?, 'Moradia', 'EXPENSE', '#D0644A', 'house') returning id", tenant);
        return new Setup(tenant, newUser(), account, category);
    }

    private UUID entry(Setup s, String amount, UUID account, UUID category) {
        return inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, direction, source_type, description, "
                        + "amount, due_date, category_id, financial_account_id, created_by) "
                        + "values (?, 'OUT', 'MANUAL', 'Aluguel', ?::numeric, current_date, ?, ?, ?) returning id",
                s.tenant(), amount, category, account, s.user());
    }

    private UUID entry(Setup s) {
        return entry(s, "1500.00", s.account(), s.category());
    }

    private UUID settlementTransaction(Setup s) {
        return inTenant(s.tenant(), "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                + "amount, transaction_date, description, created_by) values (?, 'EXPENSE', ?, 100, current_date, "
                + "'Pagamento', ?) returning id", s.tenant(), s.account(), s.user());
    }

    private UUID allocation(Setup s, UUID transaction, UUID entry, String amount, String discount) {
        return inTenant(s.tenant(), "insert into payment_allocations (tenant_id, transaction_id, scheduled_entry_id, "
                        + "amount, discount_amount) values (?, ?, ?, ?::numeric, ?::numeric) returning id",
                s.tenant(), transaction, entry, amount, discount);
    }

    @Test
    void amountMustBePositive() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> entry(s, "0", s.account(), s.category()));
    }

    @Test
    void defaultsApply() {
        Setup s = setup();
        UUID id = entry(s);

        String status = TenantContextHolder.callInTenant(s.tenant(), () -> tx.execute(st -> jdbc.queryForObject(
                "select status from scheduled_entries where id = ?", String.class, id)));

        assertThat(status).isEqualTo("PENDING");
    }

    @Test
    void canceledNeedsDateAndReason() {
        Setup s = setup();
        UUID id = entry(s);

        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update scheduled_entries set status = 'CANCELED' where id = ?", id));
        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update scheduled_entries set status = 'CANCELED', canceled_at = now() where id = ?", id));
        execInTenant(s.tenant(), "update scheduled_entries set status = 'CANCELED', canceled_at = now(), "
                + "cancel_reason = 'não vem mais' where id = ?", id);
    }

    /** Desconto de 100% não é pagamento, é cancelamento (RN-13). */
    @Test
    void allocationDiscountMustBeBelowAmount() {
        Setup s = setup();
        UUID transaction = settlementTransaction(s);

        assertSqlState(CHECK_VIOLATION, () -> allocation(s, transaction, entry(s), "100.00", "100.00"));
        allocation(s, transaction, entry(s), "100.00", "99.99");
    }

    @Test
    void allocationIsUniquePerTransactionAndEntry() {
        Setup s = setup();
        UUID transaction = settlementTransaction(s);
        UUID entry = entry(s);
        allocation(s, transaction, entry, "50.00", "0");

        assertSqlState(UNIQUE_VIOLATION, () -> allocation(s, transaction, entry, "50.00", "0"));
    }

    /** Alocação é imutável (docs/database.md §5). */
    @Test
    void appCannotUpdateNorDeleteAllocations() {
        Setup s = setup();
        UUID id = allocation(s, settlementTransaction(s), entry(s), "50.00", "0");

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "update payment_allocations set amount = 1 where id = ?", id));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from payment_allocations where id = ?", id));
    }

    /** Lançamento previsto não é apagado, só cancelado (§12 item 63). */
    @Test
    void appCannotDeleteScheduledEntries() {
        Setup s = setup();
        UUID id = entry(s);

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from scheduled_entries where id = ?", id));
    }

    @Test
    void entryOfAnotherTenantAccountOrCategoryIsRejected() {
        Setup a = setup();
        Setup b = setup();

        assertSqlState(FOREIGN_KEY_VIOLATION, () -> entry(a, "10.00", b.account(), a.category()));
        assertSqlState(FOREIGN_KEY_VIOLATION, () -> entry(a, "10.00", a.account(), b.category()));
    }

    @Test
    void tenantSeesOnlyItsOwnEntries() {
        Setup a = setup();
        Setup b = setup();
        entry(a);
        entry(b);

        Long visible = TenantContextHolder.callInTenant(a.tenant(), () -> tx.execute(st ->
                jdbc.queryForObject("select count(*) from scheduled_entries", Long.class)));

        assertThat(visible).isEqualTo(1L);
    }
}
