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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** Convite por e-mail para um espaço (docs/architecture.md §10.14, RN-120 a RN-122). Só o hash do token é guardado. */
@Entity
@Table(name = "tenant_invitations")
public class TenantInvitation {

    public enum Status {
        PENDING,
        ACCEPTED,
        REVOKED
    }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TenantRole role;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;

    @Column(name = "invited_by", nullable = false)
    private UUID invitedBy;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "accepted_by")
    private UUID acceptedBy;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TenantInvitation() {
    }

    public static TenantInvitation create(UUID tenantId, String email, TenantRole role, String tokenHash,
                                          UUID invitedBy, Instant expiresAt) {
        TenantInvitation invitation = new TenantInvitation();
        invitation.tenantId = tenantId;
        invitation.email = email;
        invitation.role = role;
        invitation.tokenHash = tokenHash;
        invitation.status = Status.PENDING;
        invitation.invitedBy = invitedBy;
        invitation.expiresAt = expiresAt;
        return invitation;
    }

    /** Token e prazo novos: o link anterior deixa de valer (RN-122). Convidar de novo também troca o papel. */
    public void renew(TenantRole newRole, String newTokenHash, UUID by, Instant newExpiresAt) {
        this.role = newRole;
        this.tokenHash = newTokenHash;
        this.invitedBy = by;
        this.expiresAt = newExpiresAt;
    }

    public void revoke() {
        this.status = Status.REVOKED;
    }

    public void accept(UUID userId, Instant at) {
        this.status = Status.ACCEPTED;
        this.acceptedBy = userId;
        this.acceptedAt = at;
    }

    public boolean isPending() {
        return status == Status.PENDING;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getEmail() { return email; }
    public TenantRole getRole() { return role; }
    public Status getStatus() { return status; }
    public UUID getInvitedBy() { return invitedBy; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
}
