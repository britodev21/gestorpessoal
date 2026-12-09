package tech.brunobrito.gestorpessoal.importing;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Restrições de import_batches, import_rows e do fingerprint em transactions (docs/database.md §3.4 e §3.6). O RLS
 * das tabelas novas é coberto por RlsCoverageTest.
 */
class ImportTablesTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String SHA = "a".repeat(64);

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private void execInTenant(UUID tenant, String sql, Object... args) {
        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status -> jdbc.update(sql, args)));
    }

    private record Setup(UUID tenant, UUID user, UUID account, UUID other, UUID category) {
    }

    private Setup setup() {
        UUID tenant = newTenant();
        UUID user = newUser();
        UUID account = inTenant(tenant, "insert into financial_accounts (tenant_id, name, account_type) "
                + "values (?, 'Banco', 'BANK') returning id", tenant);
        UUID other = inTenant(tenant, "insert into financial_accounts (tenant_id, name, account_type) "
                + "values (?, 'Carteira', 'WALLET') returning id", tenant);
        UUID category = inTenant(tenant, "insert into categories (tenant_id, name, category_type, color, icon) "
                + "values (?, 'Mercado', 'EXPENSE', '#D0644A', 'cart') returning id", tenant);
        return new Setup(tenant, user, account, other, category);
    }

    private UUID batch(Setup s, String sha, String status) {
        return inTenant(s.tenant(), "insert into import_batches (tenant_id, financial_account_id, file_name, file_type, "
                + "file_sha256, status, created_by) values (?, ?, 'extrato.csv', 'CSV', ?, ?, ?) returning id",
                s.tenant(), s.account(), sha, status, s.user());
    }

    private UUID row(Setup s, UUID batch, int number, String direction, String type, UUID category, UUID counterpart,
                     String status) {
        return inTenant(s.tenant(), "insert into import_rows (tenant_id, import_batch_id, row_number, raw_data, "
                        + "transaction_date, description, amount, direction, row_type, category_id, "
                        + "counterpart_account_id, status) values (?, ?, ?, '[\"x\"]'::jsonb, '2027-01-10', 'Mercado', "
                        + "10, ?, ?, ?, ?, ?) returning id",
                s.tenant(), batch, number, direction, type, category, counterpart, status);
    }

    private UUID transaction(Setup s, String fingerprint) {
        return inTenant(s.tenant(), "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                        + "category_id, amount, transaction_date, description, created_by, import_fingerprint) "
                        + "values (?, 'EXPENSE', ?, ?, 10, '2027-01-10', 'Mercado', ?, ?) returning id",
                s.tenant(), s.account(), s.category(), s.user(), fingerprint);
    }

    @Test
    void batchStartsProcessingAndRowStartsPending() {
        Setup s = setup();
        UUID batch = inTenant(s.tenant(), "insert into import_batches (tenant_id, financial_account_id, file_name, "
                + "file_type, file_sha256, created_by) values (?, ?, 'x.csv', 'CSV', ?, ?) returning id",
                s.tenant(), s.account(), SHA, s.user());
        UUID row = inTenant(s.tenant(), "insert into import_rows (tenant_id, import_batch_id, row_number, raw_data) "
                + "values (?, ?, 1, '[]'::jsonb) returning id", s.tenant(), batch);

        String batchStatus = TenantContextHolder.callInTenant(s.tenant(), () -> tx.execute(status ->
                jdbc.queryForObject("select status from import_batches where id = ?", String.class, batch)));
        String rowStatus = TenantContextHolder.callInTenant(s.tenant(), () -> tx.execute(status ->
                jdbc.queryForObject("select status || '/' || possible_duplicate from import_rows where id = ?",
                        String.class, row)));
        org.assertj.core.api.Assertions.assertThat(batchStatus).isEqualTo("PROCESSING");
        org.assertj.core.api.Assertions.assertThat(rowStatus).isEqualTo("PENDING/false");
    }

    @Test
    void batchChecks() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> batch(s, SHA, "DONE"));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into import_batches (tenant_id, "
                + "financial_account_id, file_name, file_type, file_sha256, created_by) values (?, ?, 'x.ofx', 'OFX', "
                + "?, ?) returning id", s.tenant(), s.account(), SHA, s.user()));
    }

    @Test
    void sameFileForSameAccountOnlyOnceWhileActive() {
        Setup s = setup();
        batch(s, SHA, "CONFIRMED");

        assertSqlState(UNIQUE_VIOLATION, () -> batch(s, SHA, "READY"));
        batch(s, SHA, "CANCELED");
        batch(s, SHA, "FAILED");
    }

    @Test
    void rowTypeMustMatchDirection() {
        Setup s = setup();
        UUID batch = batch(s, SHA, "READY");

        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 1, "IN", "EXPENSE", null, null, "VALID"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 2, "OUT", "INCOME", null, null, "VALID"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 3, null, "EXPENSE", null, null, "VALID"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 4, "SIDE", null, null, null, "INVALID"));
        row(s, batch, 5, "OUT", "TRANSFER", null, s.other(), "VALID");
        row(s, batch, 6, "IN", "TRANSFER", null, null, "VALID");
    }

    @Test
    void counterpartAndCategoryOnlyWhereTheTypeUsesThem() {
        Setup s = setup();
        UUID batch = batch(s, SHA, "READY");

        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 1, "OUT", "EXPENSE", null, s.other(), "VALID"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 2, "OUT", "TRANSFER", s.category(), s.other(), "VALID"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 3, "OUT", null, null, s.other(), "INVALID"));
        row(s, batch, 4, "OUT", "EXPENSE", s.category(), null, "VALID");
    }

    @Test
    void rowStatusAndTransactionGoTogether() {
        Setup s = setup();
        UUID batch = batch(s, SHA, "READY");

        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 1, "OUT", "EXPENSE", s.category(), null, "DONE"));
        assertSqlState(CHECK_VIOLATION, () -> row(s, batch, 2, "OUT", "EXPENSE", s.category(), null, "IMPORTED"));
        UUID row = row(s, batch, 3, "OUT", "EXPENSE", s.category(), null, "VALID");
        UUID transaction = transaction(s, "b".repeat(64));
        execInTenant(s.tenant(), "update import_rows set status = 'IMPORTED', transaction_id = ? where id = ?",
                transaction, row);
        UUID other = row(s, batch, 4, "OUT", "EXPENSE", s.category(), null, "VALID");
        assertSqlState(UNIQUE_VIOLATION, () -> execInTenant(s.tenant(), "update import_rows set status = 'IMPORTED', "
                + "transaction_id = ? where id = ?", transaction, other));
        assertSqlState(UNIQUE_VIOLATION, () -> row(s, batch, 3, "OUT", "EXPENSE", s.category(), null, "VALID"));
    }

    @Test
    void fingerprintIsUniquePerTenant() {
        Setup s = setup();
        transaction(s, "c".repeat(64));
        transaction(s, null);
        transaction(s, null);

        assertSqlState(UNIQUE_VIOLATION, () -> transaction(s, "c".repeat(64)));
    }
}
