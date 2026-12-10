package tech.brunobrito.gestorpessoal.notification.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Respostas das notificações (docs/architecture.md §10.15). */
public final class NotificationViews {

    private NotificationViews() {
    }

    public record Item(UUID id, String type, String title, String body, String link, boolean read, Instant createdAt) {
    }

    /** As últimas 50 e quantas não foram lidas. */
    public record Inbox(long unreadCount, List<Item> items) {
    }

    public record Count(long count) {
    }

    /** O que a pessoa recebe no espaço ativo (RN-130). Campos nulos no pedido são recusados. */
    public record Preferences(Boolean dueEnabled, Integer dueDaysBefore, Boolean invoiceSummaryEnabled,
                              Integer invoiceSummaryEveryDays, Boolean spendingEnabled, Boolean emailEnabled) {
    }

    /** Um limite com o gasto do mês atual; {@code categoryId} nulo é o total do mês (RN-134). */
    public record Limit(UUID id, UUID categoryId, String categoryName, String amount, String spent, int percent) {
    }
}
