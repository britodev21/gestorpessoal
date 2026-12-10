package tech.brunobrito.gestorpessoal.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class SchemaTest extends IntegrationTest {

    @Test
    void defaultCategoriesAreSeeded() {
        assertThat(jdbc.queryForList(
                "select name from default_categories where category_type = 'EXPENSE' order by sort_order", String.class))
                .containsExactly("Moradia", "Alimentação", "Transporte", "Saúde", "Educação", "Lazer", "Compras",
                        "Contas e serviços", "Impostos e taxas", "Outras despesas");
        assertThat(jdbc.queryForList(
                "select name from default_categories where category_type = 'INCOME' order by sort_order", String.class))
                .containsExactly("Salário", "Renda extra", "Investimentos", "Outras receitas");
    }

    @Test
    void emailMustBeLowercase() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into users (name, email, password_hash) values ('A', 'Ana@X.com', 'h')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void appRoleCannotWriteDefaultCategories() {
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> jdbc.update("update default_categories set name = name"));
    }

    @Test
    void appRoleCannotUpdateOrDeleteAuditLogs() {
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> jdbc.update("update audit_logs set action = action"));
        assertSqlState(INSUFFICIENT_PRIVILEGE, () -> jdbc.update("delete from audit_logs"));
    }

    @Test
    void categoriesAreInvisibleWithoutTenantContext() {
        assertThat(jdbc.queryForObject("select count(*) from categories", Long.class)).isZero();
    }
}
