package tech.brunobrito.gestorpessoal.category.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.category.domain.Category;
import tech.brunobrito.gestorpessoal.category.domain.CategoryType;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    /** Lê a categoria travando a linha até o fim da transação: alterações concorrentes esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Category c where c.id = :id")
    Optional<Category> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Lê a categoria com trava compartilhada ({@code FOR SHARE}) até o fim da transação: lançamentos não
     * se bloqueiam entre si, mas mudar o tipo, arquivar ou excluir a categoria espera por eles, e vice-versa.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select c from Category c where c.id = :id")
    Optional<Category> findByIdForShare(@Param("id") UUID id);

    boolean existsByTypeAndNameIgnoreCase(CategoryType type, String name);

    boolean existsByTypeAndNameIgnoreCaseAndIdNot(CategoryType type, String name, UUID id);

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
