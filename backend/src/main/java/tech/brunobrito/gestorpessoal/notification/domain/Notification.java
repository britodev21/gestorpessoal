package tech.brunobrito.gestorpessoal.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;

/** Um aviso para uma pessoa num espaço (docs/architecture.md §10.15). */
@Entity
@Table(name = "notifications")
public class Notification {

    public enum Type {
        DUE_SOON,
        DUE_TODAY,
        OVERDUE,
        INVOICE_DUE,
        INVOICE_SUMMARY,
        SPENDING_LIMIT
    }

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "notification_type", nullable = false, length = 50, updatable = false)
    private Type type;

    @Column(nullable = false, length = 150, updatable = false)
    private String title;

    @Column(length = 1000, updatable = false)
    private String body;

    @Column(length = 255, updatable = false)
    private String link;

    @Column(name = "dedupe_key", nullable = false, length = 150, updatable = false)
    private String dedupeKey;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "emailed_at")
    private Instant emailedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
    }

    public static Notification create(UUID tenantId, UUID userId, Type type, String title, String body, String link,
                                      String dedupeKey) {
        Notification notification = new Notification();
        notification.tenantId = tenantId;
        notification.userId = userId;
        notification.type = type;
        notification.title = title;
        notification.body = body;
        notification.link = link;
        notification.dedupeKey = dedupeKey;
        return notification;
    }

    public void markRead(Instant at) {
        if (readAt == null) {
            readAt = at;
        }
    }

    public void markEmailed(Instant at) {
        emailedAt = at;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Type getType() { return type; }
    public String getTitle() { return title; }
    public String getBody() { return body; }
    public String getLink() { return link; }
    public String getDedupeKey() { return dedupeKey; }
    public Instant getReadAt() { return readAt; }
    public Instant getEmailedAt() { return emailedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
