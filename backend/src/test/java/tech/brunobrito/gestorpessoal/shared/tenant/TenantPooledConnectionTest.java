package tech.brunobrito.gestorpessoal.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Com uma única conexão no pool, toda transação reaproveita a mesma conexão física. */
@TestPropertySource(properties = "spring.datasource.hikari.maximum-pool-size=1")
class TenantPooledConnectionTest extends IntegrationTest {

    @Test
    void reusedConnectionDoesNotKeepPreviousTenant() {
        UUID a = newTenant();
        insertCategoryIn(a, "Mercado A");

        assertThat(namesIn(a)).hasSize(1);
        assertThat(countCategoriesWithoutContext()).isZero();
    }
}
