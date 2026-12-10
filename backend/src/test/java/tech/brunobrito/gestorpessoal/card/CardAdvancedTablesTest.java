package tech.brunobrito.gestorpessoal.card;


import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Restrições da V14 (cartão avançado, docs/database.md §3.8, RN-110 a RN-116): o estorno ligado à compra e os tipos
 * de item da fatura com os sinais de cada um.
 */
class CardAdvancedTablesTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private record Setup(UUID tenant, UUID user, UUID category, UUID account, UUID card, UUID invoice, UUID next,
                         UUID purchase) {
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
        UUID invoice = inTenant(tenant, "insert into invoices (tenant_id, credit_card_id, reference_month, "
                + "closing_date, due_date) values (?, ?, '2027-03-01', '2027-03-03', '2027-03-10') returning id",
                tenant, card);
        UUID next = inTenant(tenant, "insert into invoices (tenant_id, credit_card_id, reference_month, "
                + "closing_date, due_date) values (?, ?, '2027-04-01', '2027-04-03', '2027-04-10') returning id",
                tenant, card);
        UUID purchase = inTenant(tenant, "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                        + "category_id, amount, transaction_date, description, payment_method, created_by) "
                        + "values (?, 'EXPENSE', ?, ?, 120, '2027-02-15', 'Mercado', 'CREDIT_CARD', ?) returning id",
                tenant, account, category, user);
        return new Setup(tenant, user, category, account, card, invoice, next, purchase);
    }

    private UUID refund(Setup s, UUID refunded, UUID category) {
        return inTenant(s.tenant(), "insert into transactions (tenant_id, transaction_type, financial_account_id, "
                        + "category_id, amount, transaction_date, description, payment_method, created_by, "
                        + "refunded_transaction_id) values (?, 'REFUND', ?, ?, 20, '2027-02-20', 'Estorno: Mercado', "
                        + "'CREDIT_CARD', ?, ?) returning id",
                s.tenant(), s.account(), category, s.user(), refunded);
    }

    private UUID item(Setup s, String kind, UUID transaction, String amount, UUID related) {
        return inTenant(s.tenant(), "insert into invoice_items (tenant_id, invoice_id, transaction_id, amount, "
                + "item_kind, related_invoice_id) values (?, ?, ?, ?::numeric, ?, ?) returning id",
                s.tenant(), s.invoice(), transaction, amount, kind, related);
    }

    @Test
    void aRefundPointsToThePurchaseItRefunds() {
        Setup s = setup();

        refund(s, s.purchase(), s.category());

        assertSqlState(CHECK_VIOLATION, () -> refund(s, null, s.category()));
        assertSqlState(CHECK_VIOLATION, () -> refund(s, s.purchase(), null));
        assertSqlState(FOREIGN_KEY_VIOLATION, () -> refund(s, UUID.randomUUID(), s.category()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into transactions (tenant_id, "
                        + "transaction_type, financial_account_id, category_id, amount, transaction_date, description, "
                        + "payment_method, created_by, refunded_transaction_id) values (?, 'EXPENSE', ?, ?, 10, "
                        + "'2027-02-20', 'Outra', 'CREDIT_CARD', ?, ?) returning id",
                s.tenant(), s.account(), s.category(), s.user(), s.purchase()));
    }

    @Test
    void eachKindOfInvoiceItemHasItsSign() {
        Setup s = setup();
        UUID refund = refund(s, s.purchase(), s.category());

        item(s, "PURCHASE", s.purchase(), "120", null);
        item(s, "REFUND", refund, "-20", null);
        item(s, "CARRYOVER", null, "-50", s.next());
        item(s, "CARRYOVER", null, "50", s.next());

        assertSqlState(CHECK_VIOLATION, () -> item(s, "PURCHASE", s.purchase(), "-1", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "REFUND", refund, "1", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "CHARGE", s.purchase(), "0", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "CARRYOVER", null, "0", s.next()));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "CARRYOVER", null, "5", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "PURCHASE", null, "5", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "PURCHASE", s.purchase(), "5", s.next()));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "GIFT", s.purchase(), "5", null));
        assertSqlState(CHECK_VIOLATION, () -> item(s, "CARRYOVER", refund, "5", s.next()));
    }

    @Test
    void anInvoiceCanHoldACredit() {
        Setup s = setup();

        TenantContextHolder.runInTenant(s.tenant(), () -> tx.executeWithoutResult(status ->
                jdbc.update("update invoices set total_amount = -20 where id = ?", s.invoice())));
    }

    @Test
    void existingItemsArePurchases() {
        Setup s = setup();
        UUID id = inTenant(s.tenant(), "insert into invoice_items (tenant_id, invoice_id, transaction_id, amount) "
                + "values (?, ?, ?, 120) returning id", s.tenant(), s.invoice(), s.purchase());

        String kind = TenantContextHolder.callInTenant(s.tenant(), () -> tx.execute(status -> jdbc.queryForObject(
                "select item_kind from invoice_items where id = ?", String.class, id)));
        org.assertj.core.api.Assertions.assertThat(kind).isEqualTo("PURCHASE");
    }
}
