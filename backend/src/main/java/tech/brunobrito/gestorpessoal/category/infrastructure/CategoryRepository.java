package tech.brunobrito.gestorpessoal.category.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.category.domain.Category;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    /** Copia o catálogo padrão para o tenant (RN-60). Exige o contexto do tenant aplicado na transação. */
    @Modifying
    @Query(value = """
            INSERT INTO categories (tenant_id, name, category_type, color, icon)
            SELECT :tenantId, name, category_type, color, icon
            FROM default_categories
            ORDER BY sort_order
            """, nativeQuery = true)
    int copyDefaultsToTenant(@Param("tenantId") UUID tenantId);
}
