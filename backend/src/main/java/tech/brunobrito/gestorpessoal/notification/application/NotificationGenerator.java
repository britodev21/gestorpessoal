package tech.brunobrito.gestorpessoal.notification.application;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.card.application.CreditCardResponse;
import tech.brunobrito.gestorpessoal.card.application.CreditCardService;
import tech.brunobrito.gestorpessoal.card.application.InvoiceResponse;
import tech.brunobrito.gestorpessoal.notification.domain.Notification;
import tech.brunobrito.gestorpessoal.notification.domain.NotificationPreference;
import tech.brunobrito.gestorpessoal.notification.domain.SpendingLimit;
import tech.brunobrito.gestorpessoal.notification.infrastructure.NotificationPreferenceRepository;
import tech.brunobrito.gestorpessoal.notification.infrastructure.NotificationRepository;
import tech.brunobrito.gestorpessoal.notification.infrastructure.SpendingLimitRepository;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.user.application.UserService;
import tech.brunobrito.gestorpessoal.user.application.UserView;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;

/**
 * Gera os avisos do dia de um espaço para cada pessoa ativa, conforme as preferências dela (RN-130 a RN-136), e manda
 * o e-mail diário a quem pediu. Roda com o tenant no contexto; a chave de cada aviso impede repetir (RN-135).
 */
@Component
public class NotificationGenerator {

    /** A data fixa de onde conta o "a cada X dias" do resumo da fatura (decisão 136). */
    static final LocalDate EPOCH = LocalDate.of(2000, 1, 1);
    private static final Duration KEEP_READ = Duration.ofDays(90);
    private static final int WARNING = 80;
    private static final int REACHED = 100;

    private final TenantService tenants;
    private final UserService users;
    private final ScheduleService schedule;
    private final CreditCardService cards;
    private final SpendingLimitService spendingLimits;
    private final SpendingLimitRepository limits;
    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final NotificationMailer mailer;
    private final Clock clock;
    private final String frontendBaseUrl;
    private final PlanService plans;

    public NotificationGenerator(TenantService tenants, UserService users, ScheduleService schedule,
                                 CreditCardService cards, SpendingLimitService spendingLimits,
                                 SpendingLimitRepository limits, NotificationRepository notifications,
                                 NotificationPreferenceRepository preferences, NotificationMailer mailer, Clock clock,
                                 @Value("${app.auth.frontend-base-url}") String frontendBaseUrl, PlanService plans) {
        this.plans = plans;
        this.tenants = tenants;
        this.users = users;
        this.schedule = schedule;
        this.cards = cards;
        this.spendingLimits = spendingLimits;
        this.limits = limits;
        this.notifications = notifications;
        this.preferences = preferences;
        this.mailer = mailer;
        this.clock = clock;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    /** Um aviso ainda não gravado: o mesmo texto vale para todas as pessoas que o recebem. */
    record Notice(Notification.Type type, String title, String body, String link, String key) {
    }

    /** Gera os avisos do espaço do contexto e devolve quantos foram gravados. */
    @Transactional
    public int generateForCurrentTenant() {
        UUID tenantId = TenantContextHolder.require();
        if (!plans.isPro(tenantId)) {
            return 0;
        }
        LocalDate today = tenants.today(tenantId);
        List<UUID> members = tenants.activeMemberIds(tenantId);
        Map<UUID, NotificationPreference> saved = preferences.findByUserIdIn(members).stream()
                .collect(Collectors.toMap(NotificationPreference::getUserId, Function.identity()));
        List<NotificationPreference> people = members.stream()
                .map(id -> saved.getOrDefault(id, NotificationPreference.defaults(tenantId, id)))
                .toList();

        List<CreditCardResponse> activeCards = people.stream()
                .anyMatch(p -> p.isDueEnabled() || p.isInvoiceSummaryEnabled())
                ? cards.list().stream().filter(CreditCardResponse::active).toList() : List.of();
        List<Notice> spending = people.stream().anyMatch(NotificationPreference::isSpendingEnabled)
                ? spendingNotices() : List.of();

        int created = 0;
        for (NotificationPreference person : people) {
            List<Notice> notices = new ArrayList<>();
            if (person.isDueEnabled()) {
                notices.addAll(dueNotices(today, person.getDueDaysBefore()));
                notices.addAll(invoiceDueNotices(today, person.getDueDaysBefore(), activeCards));
            }
            if (person.isInvoiceSummaryEnabled()
                    && ChronoUnit.DAYS.between(EPOCH, today) % person.getInvoiceSummaryEveryDays() == 0) {
                notices.addAll(summaryNotices(today, activeCards));
            }
            if (person.isSpendingEnabled()) {
                notices.addAll(spending);
            }
            List<Notification> fresh = notices.stream()
                    .filter(notice -> !notifications.existsByUserIdAndDedupeKey(person.getUserId(), notice.key()))
                    .map(notice -> Notification.create(tenantId, person.getUserId(), notice.type(), notice.title(),
                            notice.body(), notice.link(), notice.key()))
                    .toList();
            notifications.saveAll(fresh);
            created += fresh.size();
            if (person.isEmailEnabled() && !fresh.isEmpty()) {
                email(tenantId, person.getUserId(), fresh);
            }
        }
        notifications.deleteReadBefore(clock.instant().minus(KEEP_READ));
        return created;
    }

    /** Vencimentos dos lançamentos a pagar: N dias antes, no dia e no dia seguinte (RN-131). */
    private List<Notice> dueNotices(LocalDate today, int daysBefore) {
        List<Notice> notices = new ArrayList<>();
        for (ScheduleService.PayableDue entry : schedule.payablesDueBetween(today.minusDays(1), today.plusDays(daysBefore))) {
            long days = ChronoUnit.DAYS.between(today, entry.dueDate());
            String body = NotificationText.brl(entry.remaining()) + " · vence " + NotificationText.date(entry.dueDate());
            String link = "/previstos/" + entry.id();
            String key = "due:" + entry.id() + ":" + entry.dueDate();
            if (days > 0 && days == daysBefore) {
                notices.add(new Notice(Notification.Type.DUE_SOON,
                        entry.description() + " vence " + NotificationText.inDays(days), body, link, key + ":soon"));
            } else if (days == 0) {
                notices.add(new Notice(Notification.Type.DUE_TODAY, entry.description() + " vence hoje", body, link,
                        key + ":today"));
            } else if (days == -1) {
                notices.add(new Notice(Notification.Type.OVERDUE, entry.description() + " venceu ontem", body, link,
                        key + ":overdue"));
            }
        }
        return notices;
    }

    /** Faturas com valor a pagar: N dias antes do vencimento e no dia (RN-132). */
    private List<Notice> invoiceDueNotices(LocalDate today, int daysBefore, List<CreditCardResponse> activeCards) {
        List<Notice> notices = new ArrayList<>();
        for (CreditCardResponse card : activeCards) {
            for (InvoiceResponse invoice : cards.get(card.id()).invoices()) {
                BigDecimal remaining = new BigDecimal(invoice.remainingAmount());
                long days = ChronoUnit.DAYS.between(today, invoice.dueDate());
                boolean soon = days > 0 && days == daysBefore;
                if (remaining.signum() <= 0 || !(soon || days == 0)) continue;
                notices.add(new Notice(Notification.Type.INVOICE_DUE,
                        "Fatura do " + card.name() + " vence " + NotificationText.inDays(days),
                        NotificationText.brl(remaining) + " · vence " + NotificationText.date(invoice.dueDate()),
                        invoiceLink(card, invoice),
                        "invoice-due:" + card.id() + ":" + invoice.month() + (soon ? ":soon" : ":today")));
            }
        }
        return notices;
    }

    /** O resumo da fatura atual de cada cartão com valor (RN-133). */
    private List<Notice> summaryNotices(LocalDate today, List<CreditCardResponse> activeCards) {
        List<Notice> notices = new ArrayList<>();
        for (CreditCardResponse card : activeCards) {
            InvoiceResponse invoice = card.currentInvoice();
            if (invoice == null || new BigDecimal(invoice.totalAmount()).signum() <= 0) continue;
            notices.add(new Notice(Notification.Type.INVOICE_SUMMARY,
                    "Fatura do " + card.name() + ": " + NotificationText.brl(new BigDecimal(invoice.totalAmount()))
                            + " até agora",
                    "fecha " + NotificationText.shortDate(invoice.closingDate()) + " · vence "
                            + NotificationText.shortDate(invoice.dueDate()),
                    invoiceLink(card, invoice), "invoice-summary:" + card.id() + ":" + today));
        }
        return notices;
    }

    /** Limites do espaço que chegaram a 80% ou a 100% no mês (RN-134). */
    private List<Notice> spendingNotices() {
        List<SpendingLimit> all = limits.findAllByOrderByCreatedAtAscIdAsc();
        if (all.isEmpty()) return List.of();
        SpendingLimitService.Spending spending = spendingLimits.spendingThisMonth();
        List<Notice> notices = new ArrayList<>();
        for (SpendingLimit limit : all) {
            BigDecimal spent = spending.of(limit.getCategoryId());
            int percent = SpendingLimitService.percent(spent, limit.getAmount());
            if (percent < WARNING) continue;
            String name = limit.getCategoryId() == null ? "Gastos do mês" : SpendingLimitService.nameOf(limit, spending);
            boolean reached = percent >= REACHED;
            String title = reached
                    ? name + ": limite do mês atingido (" + percent + "%)"
                    : name + ": " + percent + "% do limite do mês";
            String body = NotificationText.brl(spent) + " de " + NotificationText.brl(limit.getAmount()) + " em "
                    + NotificationText.month(spending.month());
            notices.add(new Notice(Notification.Type.SPENDING_LIMIT, title, body,
                    "/movimentacoes?mes=" + spending.month(),
                    "limit:" + limit.getId() + ":" + spending.month() + ":" + (reached ? REACHED : WARNING)));
        }
        return notices;
    }

    private static String invoiceLink(CreditCardResponse card, InvoiceResponse invoice) {
        return "/cartoes/" + card.id() + "/faturas/" + invoice.month();
    }

    /** Um só e-mail com os avisos novos do dia (RN-136). */
    private void email(UUID tenantId, UUID userId, List<Notification> fresh) {
        UserView user = users.getUser(userId);
        List<NotificationMailer.Item> items = fresh.stream()
                .map(n -> new NotificationMailer.Item(n.getTitle(), n.getBody(), URI.create(frontendBaseUrl + n.getLink())))
                .toList();
        mailer.sendDigest(user.email(), user.name(), tenants.tenantName(tenantId), items);
        fresh.forEach(n -> n.markEmailed(clock.instant()));
    }
}
