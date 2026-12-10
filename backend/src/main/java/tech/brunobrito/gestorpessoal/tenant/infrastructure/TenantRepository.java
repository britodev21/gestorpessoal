package tech.brunobrito.gestorpessoal.tenant.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.tenant.domain.Tenant;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantStatus;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    /** Ids dos espaços na situação pedida, em ordem de id. */
    @Query("select t.id from Tenant t where t.status = :status order by t.id")
    List<UUID> findIdsByStatus(@Param("status") TenantStatus status);
}
