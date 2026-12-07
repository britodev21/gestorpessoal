package tech.brunobrito.gestorpessoal.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class TenantIsolationTest extends IntegrationTest {

    @Autowired
    TenantDatabaseContext tenantDatabaseContext;

    @Test
    void eachTenantSeesOnlyItsOwnCategories() {
        UUID a = newTenant();
        UUID b = newTenant();
        insertCategoryIn(a, "Mercado A");
        insertCategoryIn(b, "Mercado B");

        assertThat(namesIn(a)).containsExactly("Mercado A");
        assertThat(namesIn(b)).containsExactly("Mercado B");
    }

    @Test
    void writingAnotherTenantsRowIsRejected() {
        UUID a = newTenant();
        UUID b = newTenant();

        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> TenantContextHolder.runInTenant(b, () ->
                tx.executeWithoutResult(status -> jdbc.update(
                        "insert into categories (tenant_id, name, category_type, color, icon) values (?, ?, ?, ?, ?)",
                        a, "x", "EXPENSE", "#000000", "tag"))));
    }

    @Test
    void noContextMeansNoRows() {
        UUID a = newTenant();
        insertCategoryIn(a, "Mercado A");

        assertThat(countCategoriesWithoutContext()).isZero();
    }

    @Test
    void exceptionInsideTenantTransactionDoesNotLeakContext() {
        UUID a = newTenant();
        insertCategoryIn(a, "Mercado A");

        assertThatThrownBy(() -> TenantContextHolder.runInTenant(a, () ->
                tx.executeWithoutResult(status -> {
                    throw new IllegalStateException("boom");
                })))
                .isInstanceOf(IllegalStateException.class);

        assertThat(TenantContextHolder.current()).isEmpty();
        assertThat(countCategoriesWithoutContext()).isZero();
    }

    @Test
    void applyToCurrentTransactionRequiresActiveTransaction() {
        assertThatThrownBy(() -> tenantDatabaseContext.applyToCurrentTransaction(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void applyToCurrentTransactionSetsTenantInsideOpenTransaction() {
        UUID a = newTenant();
        insertCategoryIn(a, "Mercado A");

        Long visible = tx.execute(status -> {
            tenantDatabaseContext.applyToCurrentTransaction(a);
            return jdbc.queryForObject("select count(*) from categories", Long.class);
        });

        assertThat(visible).isEqualTo(1L);
    }
}
