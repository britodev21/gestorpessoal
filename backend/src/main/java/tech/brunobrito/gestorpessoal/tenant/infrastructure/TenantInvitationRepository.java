package tech.brunobrito.gestorpessoal.tenant.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantInvitation;

public interface TenantInvitationRepository extends JpaRepository<TenantInvitation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from TenantInvitation i where i.tokenHash = :tokenHash")
    Optional<TenantInvitation> findByTokenHashForUpdate(String tokenHash);

    Optional<TenantInvitation> findByTokenHash(String tokenHash);

    Optional<TenantInvitation> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<TenantInvitation> findByTenantIdAndEmailAndStatus(UUID tenantId, String email, TenantInvitation.Status status);

    List<TenantInvitation> findByTenantIdAndStatusOrderByCreatedAtAscIdAsc(UUID tenantId, TenantInvitation.Status status);
}
