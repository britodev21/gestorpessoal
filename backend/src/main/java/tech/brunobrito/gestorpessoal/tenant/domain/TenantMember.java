package tech.brunobrito.gestorpessoal.tenant.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** Vínculo de um usuário com um espaço financeiro. */
@Entity
@Table(name = "tenant_members")
public class TenantMember {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TenantRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MemberStatus status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenantMember() {
    }

    public static TenantMember owner(UUID tenantId, UUID userId) {
        TenantMember member = new TenantMember();
        member.tenantId = tenantId;
        member.userId = userId;
        member.role = TenantRole.OWNER;
        member.status = MemberStatus.ACTIVE;
        return member;
    }

    /** Quem aceita um convite (RN-121). */
    public static TenantMember member(UUID tenantId, UUID userId, TenantRole role) {
        TenantMember member = new TenantMember();
        member.tenantId = tenantId;
        member.userId = userId;
        member.role = role;
        member.status = MemberStatus.ACTIVE;
        return member;
    }

    /** Quem tinha saído ou sido removido volta com o papel do convite (RN-121). */
    public void rejoin(TenantRole newRole) {
        this.role = newRole;
        this.status = MemberStatus.ACTIVE;
    }

    public void changeRole(TenantRole newRole) {
        this.role = newRole;
    }

    /** Sai ou é removido: perde o acesso na hora (RN-124). */
    public void remove() {
        this.status = MemberStatus.REMOVED;
    }

    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    public TenantRole getRole() { return role; }
    public MemberStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
