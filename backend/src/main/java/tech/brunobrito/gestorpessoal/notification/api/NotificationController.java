package tech.brunobrito.gestorpessoal.notification.api;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.notification.application.NotificationService;
import tech.brunobrito.gestorpessoal.notification.application.NotificationViews;
import tech.brunobrito.gestorpessoal.notification.application.SpendingLimitService;

/** Avisos, preferências e limites de gasto do espaço ativo (docs/architecture.md §10.15). */
@RestController
public class NotificationController {

    static final String NOTIFICATIONS = "/api/v1/notifications";
    static final String LIMITS = "/api/v1/spending-limits";

    private final NotificationService notifications;
    private final SpendingLimitService limits;

    public NotificationController(NotificationService notifications, SpendingLimitService limits) {
        this.notifications = notifications;
        this.limits = limits;
    }

    record LimitRequest(UUID categoryId, BigDecimal amount) {
    }

    record AmountRequest(BigDecimal amount) {
    }

    private static UUID userOf(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    @GetMapping(NOTIFICATIONS)
    NotificationViews.Inbox inbox(@AuthenticationPrincipal Jwt jwt) {
        return notifications.inbox(userOf(jwt));
    }

    @GetMapping(NOTIFICATIONS + "/unread-count")
    NotificationViews.Count unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return notifications.unreadCount(userOf(jwt));
    }

    @PostMapping(NOTIFICATIONS + "/{id}/read")
    ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        notifications.read(userOf(jwt), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(NOTIFICATIONS + "/read-all")
    ResponseEntity<Void> readAll(@AuthenticationPrincipal Jwt jwt) {
        notifications.readAll(userOf(jwt));
        return ResponseEntity.noContent().build();
    }

    @GetMapping(NOTIFICATIONS + "/preferences")
    NotificationViews.Preferences preferences(@AuthenticationPrincipal Jwt jwt) {
        return notifications.preferences(userOf(jwt));
    }

    @PutMapping(NOTIFICATIONS + "/preferences")
    NotificationViews.Preferences updatePreferences(@AuthenticationPrincipal Jwt jwt,
                                                    @RequestBody NotificationViews.Preferences request) {
        return notifications.updatePreferences(userOf(jwt), request);
    }

    @GetMapping(LIMITS)
    List<NotificationViews.Limit> limits() {
        return limits.list();
    }

    @PostMapping(LIMITS)
    ResponseEntity<NotificationViews.Limit> createLimit(@RequestBody LimitRequest request) {
        NotificationViews.Limit limit = limits.create(request.categoryId(), request.amount());
        return ResponseEntity.created(URI.create(LIMITS + "/" + limit.id())).body(limit);
    }

    @PutMapping(LIMITS + "/{id}")
    NotificationViews.Limit updateLimit(@PathVariable UUID id, @RequestBody AmountRequest request) {
        return limits.update(id, request.amount());
    }

    @DeleteMapping(LIMITS + "/{id}")
    ResponseEntity<Void> deleteLimit(@PathVariable UUID id) {
        limits.delete(id);
        return ResponseEntity.noContent().build();
    }
}
