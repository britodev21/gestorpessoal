package tech.brunobrito.gestorpessoal.card;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Restrições e permissões de credit_cards, invoices, invoice_items e das colunas novas de installment_plans e
 * scheduled_entries (docs/database.md §3.4, §3.5, §3.8, §5). O RLS das tabelas novas é coberto por
 * RlsCoverageTest.
 */
class CardTablesTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private void execInTenant(UUID tenant, String sql, Object... args) {
        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status -> jdbc.update(sql, args)));
    }

    private record Setup(UUID tenant, UUID user, UUID category, UUID account, UUID card) {
    }

    private Setup setup() {
        UUID tenant = newTenant();
        UUID user = newUser();
        UUID category = inTenant(tenant, "insert into categories (tenant_id, name, category_type, color, icon) "
                + "values (?, 'Mercado', 'EXPENSE', '#D0644A', 'cart') returning id", tenant);
        UUID account = inTenant(tenant, "insert into financial_accounts (tenant_id, name, account_type) "
                + "values (?, 'Nubank', 'CREDIT_CARD') returning id", tenant);
        UUID card = inTenant(tenant, "insert into credit_cards (tenant_id, financial_account_id, brand, credit_limit, "
                + "closing_day, due_day) values (?, ?, 'MASTERCARD', 5000, 3, 10) returning id", tenant, account);
        return new Setup(tenant, user, category, account, card);
    }

    private UUID card(Setup s, String brand, int closingDay, int dueDay, String limit) {
        UUID account = inTenant(s.tenant(), "insert into financial_accounts (tenant_id, name, account_type) "
                + "values (?, ?, 'CREDIT_CARD') returning id", s.tenant(), "Cartão " + UUID.randomUUID());
        return inTenant(s.tenant(), "insert into credit_cards (tenant_id, financial_account_id, brand, credit_limit, "
                        + "closing_day, due_day) values (?, ?, ?, ?::numeric, ?, ?) returning id",
                s.tenant(), account, brand, limit, closingDay, dueDay);
    }

    private UUID invoice(Setup s, String month) {
        return inTenant(s.tenant(), "insert into invoices (tenant_id, credit_card_id, reference_month, closing_date, "
                + "due_date) values (?, ?, ?::date, '2027-03-03', '2027-03-10') returning id", s.tenant(), s.card(), month);
    }

    private UUID purchase(Setup s) {
        return inTenant(s.tenant(), "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                        + "category_id, amount, transaction_date, description, payment_method, created_by) "
                        + "values (?, 'EXPENSE', ?, ?, 120, '2027-02-15', 'Mercado', 'CREDIT_CARD', ?) returning id",
                s.tenant(), s.account(), s.category(), s.user());
    }

    private UUID item(Setup s, UUID invoice, UUID transaction, String amount) {
        return inTenant(s.tenant(), "insert into invoice_items (tenant_id, invoice_id, transaction_id, amount) "
                + "values (?, ?, ?, ?::numeric) returning id", s.tenant(), invoice, transaction, amount);
    }

    @Test
    void creditCardAccountIsAccepted() {
        setup();
    }

    @Test
    void cardChecks() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> card(s, "DINERS", 3, 10, "100"));
        assertSqlState(CHECK_VIOLATION, () -> card(s, "VISA", 32, 10, "100"));
        assertSqlState(CHECK_VIOLATION, () -> card(s, "VISA", 3, 0, "100"));
        assertSqlState(CHECK_VIOLATION, () -> card(s, "VISA", 3, 10, "-0.01"));
        card(s, "HIPERCARD", 31, 1, "0");
    }

    @Test
    void oneCardPerAccount() {
        Setup s = setup();

        assertSqlState(UNIQUE_VIOLATION, () -> inTenant(s.tenant(), "insert into credit_cards (tenant_id, "
                + "financial_account_id, brand, credit_limit, closing_day, due_day) "
                + "values (?, ?, 'VISA', 100, 3, 10) returning id", s.tenant(), s.account()));
    }

    @Test
    void invoiceMonthIsFirstDayAndUniquePerCard() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> invoice(s, "2027-03-02"));
        invoice(s, "2027-03-01");
        assertSqlState(UNIQUE_VIOLATION, () -> invoice(s, "2027-03-01"));
        assertSqlState(CHECK_VIOLATION, () -> execInTenant(s.tenant(),
                "update invoices set total_amount = -1 where credit_card_id = ?", s.card()));
    }

    @Test
    void itemChecks() {
        Setup s = setup();
        UUID invoice = invoice(s, "2027-03-01");
        UUID purchase = purchase(s);

        assertSqlState(CHECK_VIOLATION, () -> item(s, invoice, purchase, "0"));
        item(s, invoice, purchase, "120");
        // à vista: um item só por compra
        assertSqlState(UNIQUE_VIOLATION, () -> item(s, invoice, purchase, "120"));
    }

    /** Itens nunca mudam nem são apagados; faturas e cartões também não são apagados (docs/database.md §5). */
    @Test
    void appCannotUpdateItemsNorDeleteCardTables() {
        Setup s = setup();
        UUID invoice = invoice(s, "2027-03-01");
        UUID item = item(s, invoice, purchase(s), "120");

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "update invoice_items set amount = 1 where id = ?", item));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from invoice_items where id = ?", item));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from invoices where id = ?", invoice));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from credit_cards where id = ?", s.card()));
    }

    @Test
    void invoiceEntryHasNoCategoryAndIsAlwaysOut() {
        Setup s = setup();
        UUID invoice = invoice(s, "2027-03-01");
        String insert = "insert into scheduled_entries (tenant_id, direction, source_type, description, amount, "
                + "due_date, category_id, invoice_id, created_by) values (?, ?, 'INVOICE', 'Fatura Nubank — março/2027', "
                + "120, '2027-03-10', ?, ?, ?) returning id";

        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "OUT", s.category(), invoice,
                s.user()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "IN", null, invoice, s.user()));
        inTenant(s.tenant(), insert, s.tenant(), "OUT", null, invoice, s.user());
        assertSqlState(UNIQUE_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "OUT", null, invoice,
                s.user()));
    }

    @Test
    void otherEntriesStillNeedCategoryAndNoInvoice() {
        Setup s = setup();
        UUID invoice = invoice(s, "2027-03-01");

        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, "
                + "direction, source_type, description, amount, due_date, created_by) "
                + "values (?, 'OUT', 'MANUAL', 'Aluguel', 100, '2027-03-10', ?) returning id", s.tenant(), s.user()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, "
                        + "direction, source_type, description, amount, due_date, category_id, invoice_id, created_by) "
                        + "values (?, 'OUT', 'MANUAL', 'Aluguel', 100, '2027-03-10', ?, ?, ?) returning id",
                s.tenant(), s.category(), invoice, s.user()));
    }

    @Test
    void cardPlanNeedsTheTransaction() {
        Setup s = setup();
        UUID purchase = purchase(s);
        String insert = "insert into installment_plans (tenant_id, source_type, description, total_amount, "
                + "installment_count, first_due_date, transaction_id, created_by) "
                + "values (?, ?, 'Mercado', 120, 3, '2027-03-10', ?, ?) returning id";

        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "CREDIT_CARD", null, s.user()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "LOAN", purchase, s.user()));
        inTenant(s.tenant(), insert, s.tenant(), "CREDIT_CARD", purchase, s.user());
        assertSqlState(UNIQUE_VIOLATION, () -> inTenant(s.tenant(), insert, s.tenant(), "CREDIT_CARD", purchase,
                s.user()));
    }
}
