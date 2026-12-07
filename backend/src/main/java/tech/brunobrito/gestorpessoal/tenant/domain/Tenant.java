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

/** Espaço financeiro: a unidade de isolamento dos dados. */
@Entity
@Table(name = "tenants")
public class Tenant {

    public static final String DEFAULT_TIMEZONE = "America/Campo_Grande";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TenantStatus status;

    @Column(nullable = false, length = 50)
    private String timezone;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Tenant() {
    }

    public static Tenant create(String name) {
        Tenant tenant = new Tenant();
        tenant.name = name;
        tenant.status = TenantStatus.ACTIVE;
        tenant.timezone = DEFAULT_TIMEZONE;
        return tenant;
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public TenantStatus getStatus() { return status; }
    public String getTimezone() { return timezone; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
