package tech.brunobrito.gestorpessoal.tenant.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** Espaço financeiro: a unidade de isolamento dos dados. */
@Entity
@Table(name = "tenants")
public class Tenant {

    public static final String DEFAULT_TIMEZONE = "America/Campo_Grande";
    /** Tamanho da coluna {@code tenants.timezone}. */
    private static final int MAX_TIMEZONE_LENGTH = 50;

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

    /** Cria o tenant no fuso pedido, se for um fuso válido (ver {@link #resolveTimezone}). */
    public static Tenant create(String name, String requestedTimezone) {
        Tenant tenant = new Tenant();
        tenant.name = name;
        tenant.status = TenantStatus.ACTIVE;
        tenant.timezone = resolveTimezone(requestedTimezone);
        return tenant;
    }

    /**
     * O fuso pedido (o do aparelho de quem se cadastra), se for o nome de um lugar na base IANA que o Java
     * conhece ("Região/Cidade") e couber na coluna; senão, o padrão {@value #DEFAULT_TIMEZONE}.
     * Deslocamentos fixos não valem, porque não são o fuso de ninguém nem acompanham horário de verão:
     * "+03:00", nomes sem região ("UTC", "GMT") e os de {@code Etc/} e {@code SystemV/}. Navegadores com
     * proteção de privacidade informam "UTC", e o "hoje" dessa pessoa ficaria horas adiantado para sempre.
     */
    public static String resolveTimezone(String requested) {
        if (requested == null || requested.length() > MAX_TIMEZONE_LENGTH || !requested.contains("/")
                || requested.startsWith("Etc/") || requested.startsWith("SystemV/")
                || !ZoneId.getAvailableZoneIds().contains(requested)) {
            return DEFAULT_TIMEZONE;
        }
        return requested;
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
