package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Restrições, permissões e isolamento de recurrence_rules, installment_plans, installments e das colunas novas
 * de scheduled_entries (docs/database.md §3.4, §3.5, §4, §5).
 */
class RecurrenceTablesTest extends IntegrationTest {

    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";

    private UUID inTenant(UUID tenant, String sql, Object... args) {
        return TenantContextHolder.callInTenant(tenant, () -> tx.execute(status ->
                jdbc.queryForObject(sql, UUID.class, args)));
    }

    private void execInTenant(UUID tenant, String sql, Object... args) {
        TenantContextHolder.runInTenant(tenant, () -> tx.executeWithoutResult(status -> jdbc.update(sql, args)));
    }

    private record Setup(UUID tenant, UUID user, UUID category) {
    }

    private Setup setup() {
        UUID tenant = newTenant();
        UUID category = inTenant(tenant, "insert into categories (tenant_id, name, category_type, color, icon) "
                + "values (?, 'Moradia', 'EXPENSE', '#D0644A', 'house') returning id", tenant);
        return new Setup(tenant, newUser(), category);
    }

    private UUID rule(Setup s, int interval, String start, String end) {
        return inTenant(s.tenant(), "insert into recurrence_rules (tenant_id, direction, description, amount, "
                        + "category_id, frequency, interval_count, start_date, end_date, next_occurrence, created_by) "
                        + "values (?, 'OUT', 'Internet', 120, ?, 'MONTHLY', ?, ?::date, ?::date, ?::date, ?) returning id",
                s.tenant(), s.category(), interval, start, end, start, s.user());
    }

    private UUID rule(Setup s) {
        return rule(s, 1, "2027-01-05", null);
    }

    private UUID plan(Setup s, int count) {
        return inTenant(s.tenant(), "insert into installment_plans (tenant_id, description, total_amount, "
                        + "installment_count, first_due_date, category_id, created_by) "
                        + "values (?, 'Geladeira', 1000, ?, '2027-01-31', ?, ?) returning id",
                s.tenant(), count, s.category(), s.user());
    }

    private UUID installment(Setup s, UUID plan, int number) {
        return inTenant(s.tenant(), "insert into installments (tenant_id, installment_plan_id, number, amount, "
                + "due_date) values (?, ?, ?, 333.33, '2027-01-31') returning id", s.tenant(), plan, number);
    }

    private UUID occurrence(Setup s, UUID rule, String date) {
        return inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, direction, source_type, description, "
                        + "amount, due_date, category_id, recurrence_rule_id, recurrence_date, created_by) "
                        + "values (?, 'OUT', 'RECURRENCE', 'Internet', 120, ?::date, ?, ?, ?::date, ?) returning id",
                s.tenant(), date, s.category(), rule, date, s.user());
    }

    private UUID installmentEntry(Setup s, String direction, UUID installment) {
        return inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, direction, source_type, description, "
                        + "amount, due_date, category_id, installment_id, created_by) "
                        + "values (?, ?, 'INSTALLMENT', 'Geladeira (1/3)', 333.33, '2027-01-31', ?, ?, ?) returning id",
                s.tenant(), direction, s.category(), installment, s.user());
    }

    @Test
    void intervalMustBeBetween1And99() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> rule(s, 0, "2027-01-05", null));
        assertSqlState(CHECK_VIOLATION, () -> rule(s, 100, "2027-01-05", null));
        rule(s, 99, "2027-01-05", null);
    }

    @Test
    void endBeforeStartIsRejected() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> rule(s, 1, "2027-01-05", "2027-01-04"));
        rule(s, 1, "2027-01-05", "2027-01-05");
    }

    @Test
    void installmentCountBetween1And480() {
        Setup s = setup();

        assertSqlState(CHECK_VIOLATION, () -> plan(s, 0));
        assertSqlState(CHECK_VIOLATION, () -> plan(s, 481));
        plan(s, 480);
    }

    /** O cronograma original nunca muda (RN-30, docs/database.md §5). */
    @Test
    void appCannotUpdateNorDeleteInstallments() {
        Setup s = setup();
        UUID id = installment(s, plan(s, 3), 1);

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "update installments set amount = 1 where id = ?", id));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from installments where id = ?", id));
    }

    /** Regra e parcelamento são encerrados ou cancelados, nunca excluídos. */
    @Test
    void appCannotDeleteRulesNorPlans() {
        Setup s = setup();
        UUID rule = rule(s);
        UUID plan = plan(s, 3);

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from recurrence_rules where id = ?", rule));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> execInTenant(s.tenant(),
                "delete from installment_plans where id = ?", plan));
    }

    @Test
    void recurrenceEntryNeedsRuleAndDate() {
        Setup s = setup();
        UUID rule = rule(s);

        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, "
                        + "direction, source_type, description, amount, due_date, category_id, created_by) "
                        + "values (?, 'OUT', 'RECURRENCE', 'Internet', 120, current_date, ?, ?) returning id",
                s.tenant(), s.category(), s.user()));
        assertSqlState(CHECK_VIOLATION, () -> inTenant(s.tenant(), "insert into scheduled_entries (tenant_id, "
                        + "direction, source_type, description, amount, due_date, category_id, recurrence_rule_id, "
                        + "created_by) values (?, 'OUT', 'MANUAL', 'Internet', 120, current_date, ?, ?, ?) returning id",
                s.tenant(), s.category(), rule, s.user()));
    }

    /** Cada ocorrência é gerada uma vez só (RN-22). */
    @Test
    void occurrenceIsUniquePerRule() {
        Setup s = setup();
        UUID rule = rule(s);
        occurrence(s, rule, "2027-01-05");

        assertSqlState(UNIQUE_VIOLATION, () -> occurrence(s, rule, "2027-01-05"));
        occurrence(s, rule, "2027-02-05");
    }

    /** Parcelamento é sempre a pagar (RN-37). */
    @Test
    void installmentEntryMustBeOut() {
        Setup s = setup();
        UUID installment = installment(s, plan(s, 3), 1);

        assertSqlState(CHECK_VIOLATION, () -> installmentEntry(s, "IN", installment));
        installmentEntry(s, "OUT", installment);
    }

    @Test
    void installmentHasOneEntry() {
        Setup s = setup();
        UUID installment = installment(s, plan(s, 3), 1);
        installmentEntry(s, "OUT", installment);

        assertSqlState(UNIQUE_VIOLATION, () -> installmentEntry(s, "OUT", installment));
    }

    @Test
    void tenantSeesOnlyItsOwnRulesAndPlans() {
        Setup a = setup();
        Setup b = setup();
        rule(a);
        rule(b);
        installment(a, plan(a, 3), 1);
        installment(b, plan(b, 3), 1);

        Long visible = TenantContextHolder.callInTenant(a.tenant(), () -> tx.execute(st -> jdbc.queryForObject(
                "select (select count(*) from recurrence_rules) + (select count(*) from installment_plans) "
                        + "+ (select count(*) from installments)", Long.class)));

        assertThat(visible).isEqualTo(3L);
    }
}
