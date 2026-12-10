package tech.brunobrito.gestorpessoal.tenant.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.tenant.domain.MemberStatus;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantMember;

public interface TenantMemberRepository extends JpaRepository<TenantMember, UUID> {

    List<TenantMember> findByUserIdAndStatus(UUID userId, MemberStatus status);

    Optional<TenantMember> findByTenantIdAndUserId(UUID tenantId, UUID userId);

    Optional<TenantMember> findByIdAndTenantId(UUID id, UUID tenantId);

    List<TenantMember> findByTenantIdAndStatusOrderByCreatedAtAscIdAsc(UUID tenantId, MemberStatus status);
}
