package tech.brunobrito.gestorpessoal.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Restrições e isolamento da tabela financial_accounts (docs/database.md §3.3 e §4). */
class FinancialAccountsTableTest extends IntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";

    private void insertAccount(UUID contextTenant, UUID rowTenant, String name, String type) {
        TenantContextHolder.runInTenant(contextTenant, () -> tx.executeWithoutResult(status -> jdbc.update(
                "insert into financial_accounts (tenant_id, name, account_type) values (?, ?, ?)",
                rowTenant, name, type)));
    }

    private void insertAccount(UUID tenant, String name) {
        insertAccount(tenant, tenant, name, "BANK");
    }

    @Test
    void defaultsApply() {
        UUID tenant = newTenant();
        insertAccount(tenant, "Nubank");

        Map<String, Object> row = TenantContextHolder.callInTenant(tenant, () -> tx.execute(status -> jdbc.queryForMap(
                "select currency, is_active from financial_accounts")));

        assertThat(row.get("currency")).isEqualTo("BRL");
        assertThat(row.get("is_active")).isEqualTo(true);
    }

    /** O saldo inicial virou movimentação (RN-03): a conta não guarda mais saldo nenhum. */
    @Test
    void accountHasNoBalanceColumns() {
        assertThat(jdbc.queryForList("select column_name from information_schema.columns "
                + "where table_name = 'financial_accounts' and column_name like '%balance%'", String.class)).isEmpty();
    }

    @Test
    void unknownTypeIsRejected() {
        UUID tenant = newTenant();

        assertSqlState(CHECK_VIOLATION, () -> insertAccount(tenant, tenant, "Poupança", "SAVINGS"));
        insertAccount(tenant, tenant, "Cartão", "CREDIT_CARD");
    }

    @Test
    void otherCurrencyIsRejected() {
        UUID tenant = newTenant();

        assertSqlState(CHECK_VIOLATION, () -> TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(
                status -> jdbc.update("insert into financial_accounts (tenant_id, name, account_type, currency) "
                        + "values (?, 'Wise', 'BANK', 'USD')", tenant))));
    }

    @Test
    void nameIsUniquePerTenantIgnoringCase() {
        UUID a = newTenant();
        UUID b = newTenant();
        insertAccount(a, "Nubank");

        assertSqlState(UNIQUE_VIOLATION, () -> insertAccount(a, "nubank"));
        insertAccount(b, "Nubank");
    }

    @Test
    void tenantSeesOnlyItsOwnAccounts() {
        UUID a = newTenant();
        UUID b = newTenant();
        insertAccount(a, "Conta A");
        insertAccount(b, "Conta B");

        List<String> visible = TenantContextHolder.callInTenant(a, () -> tx.execute(status ->
                jdbc.queryForList("select name from financial_accounts", String.class)));

        assertThat(visible).containsExactly("Conta A");
    }

    @Test
    void insertingIntoAnotherTenantIsRejected() {
        UUID a = newTenant();
        UUID b = newTenant();

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> insertAccount(a, b, "Intrusa", "BANK"));
    }
}
