package tech.brunobrito.gestorpessoal.notification.application;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.notification.domain.Notification;
import tech.brunobrito.gestorpessoal.notification.domain.NotificationPreference;
import tech.brunobrito.gestorpessoal.notification.infrastructure.NotificationPreferenceRepository;
import tech.brunobrito.gestorpessoal.notification.infrastructure.NotificationRepository;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/** Os avisos e as preferências da pessoa no espaço ativo (docs/architecture.md §10.15, RN-130, RN-137). */
@Service
public class NotificationService {

    private static final int INBOX_SIZE = 50;

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, NotificationPreferenceRepository preferences,
                               Clock clock) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public NotificationViews.Inbox inbox(UUID userId) {
        return new NotificationViews.Inbox(notifications.countByUserIdAndReadAtIsNull(userId),
                notifications.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(0, INBOX_SIZE)).stream()
                        .map(NotificationService::item).toList());
    }

    @Transactional(readOnly = true)
    public NotificationViews.Count unreadCount(UUID userId) {
        return new NotificationViews.Count(notifications.countByUserIdAndReadAtIsNull(userId));
    }

    @Transactional
    public void read(UUID userId, UUID id) {
        notifications.findByIdAndUserId(id, userId).orElseThrow(NotificationException::notFound).markRead(clock.instant());
    }

    @Transactional
    public void readAll(UUID userId) {
        notifications.markAllRead(userId, clock.instant());
    }

    @Transactional(readOnly = true)
    public NotificationViews.Preferences preferences(UUID userId) {
        return view(preferences.findByUserId(userId)
                .orElseGet(() -> NotificationPreference.defaults(TenantContextHolder.require(), userId)));
    }

    /** Grava as preferências (RN-130): de 0 a 15 dias antes e a cada 1 a 30 dias. */
    @Transactional
    public NotificationViews.Preferences updatePreferences(UUID userId, NotificationViews.Preferences command) {
        Map<String, String> errors = new LinkedHashMap<>();
        Integer days = command.dueDaysBefore();
        Integer every = command.invoiceSummaryEveryDays();
        if (days == null || days < 0 || days > 15) errors.put("dueDaysBefore", "Use de 0 a 15 dias.");
        if (every == null || every < 1 || every > 30) errors.put("invoiceSummaryEveryDays", "Use de 1 a 30 dias.");
        if (!errors.isEmpty()) {
            throw NotificationException.invalid(errors);
        }
        NotificationPreference preference = preferences.findByUserId(userId)
                .orElseGet(() -> NotificationPreference.defaults(TenantContextHolder.require(), userId));
        preference.change(isTrue(command.dueEnabled()), days, isTrue(command.invoiceSummaryEnabled()), every,
                isTrue(command.spendingEnabled()), isTrue(command.emailEnabled()));
        return view(preferences.save(preference));
    }

    private static boolean isTrue(Boolean value) {
        return Boolean.TRUE.equals(value);
    }

    private static NotificationViews.Preferences view(NotificationPreference preference) {
        return new NotificationViews.Preferences(preference.isDueEnabled(), preference.getDueDaysBefore(),
                preference.isInvoiceSummaryEnabled(), preference.getInvoiceSummaryEveryDays(),
                preference.isSpendingEnabled(), preference.isEmailEnabled());
    }

    private static NotificationViews.Item item(Notification notification) {
        return new NotificationViews.Item(notification.getId(), notification.getType().name(), notification.getTitle(),
                notification.getBody(), notification.getLink(), notification.getReadAt() != null,
                notification.getCreatedAt());
    }
}
