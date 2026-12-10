package tech.brunobrito.gestorpessoal.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.card;
import static tech.brunobrito.gestorpessoal.support.Cards.purchase;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.notification.application.NotificationJob;
import tech.brunobrito.gestorpessoal.notification.application.NotificationMailer;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Notificações (docs/architecture.md §10.15, RN-130 a RN-137). Hoje é 15/01/2027 em Campo Grande. */
class NotificationApiTest extends IntegrationTest {

    private static final String NOTIFICATIONS = "/api/v1/notifications";
    private static final String PREFERENCES = NOTIFICATIONS + "/preferences";
    private static final String LIMITS = "/api/v1/spending-limits";
    private static final String ENTRIES = "/api/v1/scheduled-entries";
    private static final LocalDate TODAY = LocalDate.parse("2027-01-15");

    @Autowired
    NotificationJob job;

    @MockitoBean
    NotificationMailer mailer;

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private record Session(RegisteredUser user, String tenant, String bank, String food, String home) {
    }

    private Session session(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        MvcTestResult bank = call(HttpMethod.POST, "/api/v1/accounts", user, tenant, Map.of("name", "Banco", "type", "BANK"));
        return new Session(user, tenant, json(bank, "$.id"), categoryIdByName(user, tenant, "Alimentação"),
                categoryIdByName(user, tenant, "Moradia"));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String due(Session s, String direction, String description, String amount, LocalDate dueDate) {
        MvcTestResult result = send(s, HttpMethod.POST, ENTRIES, entry(direction, description, amount, dueDate,
                direction.equals("OUT") ? s.home() : categoryIdByName(s.user(), s.tenant(), "Salário")));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private Map<String, Object> preferences(boolean due, int daysBefore, boolean summary, int every, boolean spending,
                                            boolean email) {
        Map<String, Object> body = new HashMap<>();
        body.put("dueEnabled", due);
        body.put("dueDaysBefore", daysBefore);
        body.put("invoiceSummaryEnabled", summary);
        body.put("invoiceSummaryEveryDays", every);
        body.put("spendingEnabled", spending);
        body.put("emailEnabled", email);
        return body;
    }

    private List<String> titles(Session s) {
        return json(send(s, HttpMethod.GET, NOTIFICATIONS, null), "$.items[*].title");
    }

    @Test
    void preferencesStartWithTheDefaultsAndCanBeChanged() {
        Session s = session("Ana Souza");

        MvcTestResult defaults = send(s, HttpMethod.GET, PREFERENCES, null);
        assertThat(defaults).bodyJson().extractingPath("$.dueEnabled").isEqualTo(true);
        assertThat(defaults).bodyJson().extractingPath("$.dueDaysBefore").isEqualTo(3);
        assertThat(defaults).bodyJson().extractingPath("$.invoiceSummaryEnabled").isEqualTo(true);
        assertThat(defaults).bodyJson().extractingPath("$.invoiceSummaryEveryDays").isEqualTo(3);
        assertThat(defaults).bodyJson().extractingPath("$.spendingEnabled").isEqualTo(true);
        assertThat(defaults).bodyJson().extractingPath("$.emailEnabled").isEqualTo(false);

        MvcTestResult invalid = send(s, HttpMethod.PUT, PREFERENCES, preferences(true, 16, true, 0, true, false));
        assertThat(invalid).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(invalid).bodyJson().extractingPath("$.errors.dueDaysBefore").isEqualTo("Use de 0 a 15 dias.");
        assertThat(invalid).bodyJson().extractingPath("$.errors.invoiceSummaryEveryDays").isEqualTo("Use de 1 a 30 dias.");

        assertThat(send(s, HttpMethod.PUT, PREFERENCES, preferences(false, 5, true, 7, false, true))).hasStatus(HttpStatus.OK);
        MvcTestResult saved = send(s, HttpMethod.GET, PREFERENCES, null);
        assertThat(saved).bodyJson().extractingPath("$.dueEnabled").isEqualTo(false);
        assertThat(saved).bodyJson().extractingPath("$.dueDaysBefore").isEqualTo(5);
        assertThat(saved).bodyJson().extractingPath("$.invoiceSummaryEveryDays").isEqualTo(7);
        assertThat(saved).bodyJson().extractingPath("$.emailEnabled").isEqualTo(true);
    }

    @Test
    void spendingLimitsAreOneTotalAndOnePerExpenseCategory() {
        Session s = session("Ana Souza");

        assertThat(send(s, HttpMethod.POST, LIMITS, limit(null, "3000"))).hasStatus(HttpStatus.CREATED);
        MvcTestResult total = send(s, HttpMethod.POST, LIMITS, limit(null, "2000"));
        assertThat(total).hasStatus(HttpStatus.CONFLICT);
        assertThat(total).bodyJson().extractingPath("$.detail").isEqualTo("Já existe um limite para o total do mês.");
        MvcTestResult food = send(s, HttpMethod.POST, LIMITS, limit(s.food(), "1000"));
        assertThat(food).hasStatus(HttpStatus.CREATED);
        MvcTestResult again = send(s, HttpMethod.POST, LIMITS, limit(s.food(), "900"));
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat(again).bodyJson().extractingPath("$.detail").isEqualTo("Já existe um limite para esta categoria.");
        MvcTestResult income = send(s, HttpMethod.POST, LIMITS,
                limit(categoryIdByName(s.user(), s.tenant(), "Salário"), "100"));
        assertThat(income).bodyJson().extractingPath("$.errors.categoryId").isEqualTo("Escolha uma categoria de despesa.");
        MvcTestResult zero = send(s, HttpMethod.POST, LIMITS, limit(s.home(), "0"));
        assertThat(zero).bodyJson().extractingPath("$.errors.amount").isEqualTo("O valor deve ser maior que zero.");

        send(s, HttpMethod.POST, "/api/v1/transactions", movement("EXPENSE", s.bank(), null, s.food(), "250"));
        String foodId = json(food, "$.id");
        assertThat(send(s, HttpMethod.PUT, LIMITS + "/" + foodId, Map.of("amount", "1200"))).hasStatus(HttpStatus.OK);
        MvcTestResult list = send(s, HttpMethod.GET, LIMITS, null);
        assertThat(list).bodyJson().extractingPath("$.length()").isEqualTo(2);
        assertThat(list).bodyJson().extractingPath("$[0].categoryId").isNull();
        assertThat(list).bodyJson().extractingPath("$[1].amount").isEqualTo("1200.00");
        assertThat(list).bodyJson().extractingPath("$[1].spent").isEqualTo("250.00");
        assertThat(list).bodyJson().extractingPath("$[1].percent").isEqualTo(20);

        assertThat(send(s, HttpMethod.DELETE, LIMITS + "/" + foodId, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(s, HttpMethod.GET, LIMITS, null)).bodyJson().extractingPath("$.length()").isEqualTo(1);
    }

    private static Map<String, Object> limit(String categoryId, String amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("categoryId", categoryId);
        body.put("amount", amount);
        return body;
    }

    @Test
    void dueDatesAreRemindedBeforeOnTheDayAndTheDayAfterOnce() {
        Session s = session("Ana Souza");
        String light = due(s, "OUT", "Conta de luz", "180", TODAY.plusDays(3));
        due(s, "OUT", "Internet", "120", TODAY);
        due(s, "OUT", "Aluguel", "1500", TODAY.minusDays(1));
        due(s, "OUT", "Água", "90", TODAY.plusDays(1));
        due(s, "OUT", "Condomínio", "400", TODAY.minusDays(2));
        due(s, "IN", "Salário", "5000", TODAY);

        job.run();
        job.run();

        MvcTestResult list = send(s, HttpMethod.GET, NOTIFICATIONS, null);
        assertThat(list).bodyJson().extractingPath("$.unreadCount").isEqualTo(3);
        assertThat(titles(s)).containsExactlyInAnyOrder("Conta de luz vence em 3 dias", "Internet vence hoje",
                "Aluguel venceu ontem");
        List<String> links = json(list, "$.items[?(@.title == 'Conta de luz vence em 3 dias')].link");
        assertThat(links).containsExactly("/previstos/" + light);
        List<String> bodies = json(list, "$.items[?(@.title == 'Conta de luz vence em 3 dias')].body");
        assertThat(bodies).containsExactly("R$ 180,00 · vence 18/01/2027");
    }

    @Test
    void theCardInvoiceIsSummarizedAndRemindedBeforeItIsDue() {
        Session s = session("Ana Souza");
        MvcTestResult created = send(s, HttpMethod.POST, CARDS, card("Visa", "VISA", "5000", 16, 18));
        String cardId = json(created, "$.id");
        send(s, HttpMethod.POST, "/api/v1/transactions", purchase(json(created, "$.accountId"), s.food(), "230", TODAY, null));
        MvcTestResult cardNow = send(s, HttpMethod.GET, CARDS + "/" + cardId, null);
        String month = json(cardNow, "$.currentInvoice.month");
        LocalDate dueDate = LocalDate.parse(json(cardNow, "$.currentInvoice.dueDate"));
        int days = (int) ChronoUnit.DAYS.between(TODAY, dueDate);
        assertThat(days).isBetween(1, 15);
        send(s, HttpMethod.PUT, PREFERENCES, preferences(true, days, true, 1, true, false));

        job.run();

        MvcTestResult list = send(s, HttpMethod.GET, NOTIFICATIONS, null);
        assertThat(titles(s)).containsExactlyInAnyOrder("Fatura do Visa: R$ 230,00 até agora",
                "Fatura do Visa vence em " + days + " dias");
        List<String> links = json(list, "$.items[*].link");
        assertThat(links).containsOnly("/cartoes/" + cardId + "/faturas/" + month);
    }

    @Test
    void spendingWarnsAt80AndAt100PercentOfALimitOncePerMonth() {
        Session s = session("Ana Souza");
        send(s, HttpMethod.POST, LIMITS, limit(s.food(), "1000"));
        send(s, HttpMethod.POST, LIMITS, limit(null, "5000"));
        send(s, HttpMethod.POST, "/api/v1/transactions", movement("EXPENSE", s.bank(), null, s.food(), "820"));

        job.run();
        assertThat(titles(s)).containsExactly("Alimentação: 82% do limite do mês");

        send(s, HttpMethod.POST, "/api/v1/transactions", movement("EXPENSE", s.bank(), null, s.food(), "200"));
        job.run();
        job.run();

        assertThat(titles(s)).containsExactlyInAnyOrder("Alimentação: 82% do limite do mês",
                "Alimentação: limite do mês atingido (102%)");
        List<String> bodies = json(send(s, HttpMethod.GET, NOTIFICATIONS, null),
                "$.items[?(@.title == 'Alimentação: limite do mês atingido (102%)')].body");
        assertThat(bodies).containsExactly("R$ 1.020,00 de R$ 1.000,00 em janeiro");
    }

    @Test
    void notificationsAreReadOneByOneOrAllAtOnce() {
        Session s = session("Ana Souza");
        due(s, "OUT", "Internet", "120", TODAY);
        due(s, "OUT", "Aluguel", "1500", TODAY.minusDays(1));
        job.run();
        List<String> ids = json(send(s, HttpMethod.GET, NOTIFICATIONS, null), "$.items[*].id");

        assertThat(send(s, HttpMethod.POST, NOTIFICATIONS + "/" + ids.get(0) + "/read", null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(s, HttpMethod.GET, NOTIFICATIONS + "/unread-count", null)).bodyJson()
                .extractingPath("$.count").isEqualTo(1);
        assertThat(send(s, HttpMethod.POST, NOTIFICATIONS + "/read-all", null)).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult after = send(s, HttpMethod.GET, NOTIFICATIONS, null);
        assertThat(after).bodyJson().extractingPath("$.unreadCount").isEqualTo(0);
        assertThat(after).bodyJson().extractingPath("$.items[*].read").isEqualTo(List.of(true, true));
    }

    @Test
    void turnedOffKindsGenerateNothingAndOthersSeeOnlyTheirOwn() {
        Session s = session("Ana Souza");
        Session other = session("Bruno Lima");
        send(other, HttpMethod.PUT, PREFERENCES, preferences(false, 3, false, 3, false, false));
        due(s, "OUT", "Internet", "120", TODAY);
        due(other, "OUT", "Internet", "120", TODAY);

        job.run();

        assertThat(titles(s)).containsExactly("Internet vence hoje");
        assertThat(titles(other)).isEmpty();
    }

    @Test
    void theDailyEmailBringsTheNewNoticesOnce() {
        Session s = session("Ana Souza");
        send(s, HttpMethod.PUT, PREFERENCES, preferences(true, 3, true, 3, true, true));
        due(s, "OUT", "Internet", "120", TODAY);
        due(s, "OUT", "Aluguel", "1500", TODAY.minusDays(1));

        job.run();
        job.run();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<NotificationMailer.Item>> items = ArgumentCaptor.forClass(List.class);
        verify(mailer, times(1)).sendDigest(eq(s.user().email()), eq("Ana Souza"), eq("Finanças de Ana"), items.capture());
        assertThat(items.getValue()).extracting(NotificationMailer.Item::title)
                .containsExactlyInAnyOrder("Internet vence hoje", "Aluguel venceu ontem");
        assertThat(items.getValue().get(0).link().toString()).startsWith("http://localhost:5173/previstos/");
    }

    @Test
    void withoutEmailNothingIsSent() {
        Session s = session("Ana Souza");
        due(s, "OUT", "Internet", "120", TODAY);

        job.run();

        verify(mailer, never()).sendDigest(eq(s.user().email()), anyString(), anyString(), any());
    }
}
