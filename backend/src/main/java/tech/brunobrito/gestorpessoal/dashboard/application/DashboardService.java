package tech.brunobrito.gestorpessoal.dashboard.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService.OpenEntry;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService.PeriodTotals;

/**
 * A visão geral e a agenda (docs/architecture.md §10.7, RN-40 a RN-42). Só lê, pelos serviços públicos de contas,
 * movimentações e lançamentos previstos; "hoje" é o do fuso do espaço (RN-80).
 */
@Service
public class DashboardService {

    private static final int FLOW_MONTHS = 6;
    private static final int UPCOMING = 5;

    private final AccountService accounts;
    private final TransactionService transactions;
    private final ScheduleService schedule;
    private final TenantService tenantService;

    public DashboardService(AccountService accounts, TransactionService transactions, ScheduleService schedule,
                            TenantService tenantService) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.schedule = schedule;
        this.tenantService = tenantService;
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        LocalDate today = today();
        YearMonth month = YearMonth.from(today);
        BigDecimal balance = accounts.activeBalance();
        List<OpenEntry> open = schedule.openEntries();
        PeriodTotals totals = transactions.totalsBetween(month.atDay(1), month.atEndOfMonth());
        LocalDate projectedDate = month.atEndOfMonth();
        return new DashboardResponse(month.toString(), today, money(balance),
                money(sum(open, OpenEntry::invoice)), money(totals.income()), money(totals.expense()),
                new DashboardResponse.Overdue(count(open, e -> !e.receivable() && e.dueDate().isBefore(today)),
                        count(open, e -> e.receivable() && e.dueDate().isBefore(today))),
                split(open, today, today.plusDays(7)), split(open, today, today.plusDays(30)), projectedDate,
                money(projected(balance, open, projectedDate)), categories(month), flow(month),
                schedule.upcoming(UPCOMING));
    }

    /**
     * A agenda do mês ("aaaa-mm"; nulo é o mês atual): os lançamentos que vencem nele, sem os cancelados (RN-41), e
     * o saldo previsto no fim de cada dia de max(hoje, 1º dia) até o último dia; mês passado não tem previsão.
     */
    @Transactional(readOnly = true)
    public AgendaResponse agenda(String month) {
        LocalDate today = today();
        YearMonth target = month == null ? YearMonth.from(today) : parse(month);
        List<AgendaResponse.Day> projection = new ArrayList<>();
        LocalDate last = target.atEndOfMonth();
        if (!last.isBefore(today)) {
            BigDecimal balance = accounts.activeBalance();
            List<OpenEntry> open = schedule.openEntries();
            LocalDate first = target.atDay(1).isBefore(today) ? today : target.atDay(1);
            for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
                projection.add(new AgendaResponse.Day(day, money(projected(balance, open, day))));
            }
        }
        return new AgendaResponse(target.toString(), today, schedule.calendar(target.atDay(1), last), projection);
    }

    private static YearMonth parse(String month) {
        try {
            return YearMonth.parse(month);
        } catch (DateTimeParseException ex) {
            throw DashboardException.invalidMonth();
        }
    }

    /**
     * Saldo previsto em {@code date} (RN-42): o saldo nas contas mais o restante a receber e menos o restante a pagar
     * dos lançamentos em aberto que vencem até a data, atrasados incluídos; as faturas entram como a pagar.
     */
    static BigDecimal projected(BigDecimal balance, List<OpenEntry> open, LocalDate date) {
        BigDecimal result = balance;
        for (OpenEntry entry : open) {
            if (!entry.dueDate().isAfter(date)) {
                result = entry.receivable() ? result.add(entry.remaining()) : result.subtract(entry.remaining());
            }
        }
        return result;
    }

    private static DashboardResponse.Split split(List<OpenEntry> open, LocalDate from, LocalDate to) {
        Predicate<OpenEntry> inRange = e -> !e.dueDate().isBefore(from) && !e.dueDate().isAfter(to);
        return new DashboardResponse.Split(money(sum(open, inRange.and(e -> !e.receivable()))),
                money(sum(open, inRange.and(OpenEntry::receivable))));
    }

    private static DashboardResponse.Count count(List<OpenEntry> open, Predicate<OpenEntry> filter) {
        return new DashboardResponse.Count((int) open.stream().filter(filter).count(), money(sum(open, filter)));
    }

    private static BigDecimal sum(List<OpenEntry> open, Predicate<OpenEntry> filter) {
        return open.stream().filter(filter).map(OpenEntry::remaining).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Despesas do mês por categoria, da maior para a menor (RN-17). */
    private List<DashboardResponse.CategoryAmount> categories(YearMonth month) {
        return sortedCategories(transactions.expensesByCategory(month.atDay(1), month.atEndOfMonth()));
    }

    /** As somas por categoria da maior para a menor; no empate, pela categoria, para a ordem não variar. */
    static List<DashboardResponse.CategoryAmount> sortedCategories(Map<UUID, BigDecimal> sums) {
        return sums.entrySet().stream()
                .sorted(Map.Entry.<UUID, BigDecimal>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new DashboardResponse.CategoryAmount(entry.getKey(), money(entry.getValue())))
                .toList();
    }

    /** Receitas e despesas dos últimos 6 meses, do mais antigo ao atual. */
    private List<DashboardResponse.MonthFlow> flow(YearMonth current) {
        List<DashboardResponse.MonthFlow> months = new ArrayList<>();
        for (int back = FLOW_MONTHS - 1; back >= 0; back--) {
            YearMonth month = current.minusMonths(back);
            PeriodTotals totals = transactions.totalsBetween(month.atDay(1), month.atEndOfMonth());
            months.add(new DashboardResponse.MonthFlow(month.toString(), money(totals.income()),
                    money(totals.expense())));
        }
        return months;
    }

    LocalDate today() {
        return tenantService.today(TenantContextHolder.require());
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
