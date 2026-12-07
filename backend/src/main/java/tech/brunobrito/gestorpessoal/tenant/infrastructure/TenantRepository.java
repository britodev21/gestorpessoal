package tech.brunobrito.gestorpessoal.tenant.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.tenant.domain.Tenant;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
}
