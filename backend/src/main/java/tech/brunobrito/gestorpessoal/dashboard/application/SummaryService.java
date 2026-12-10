package tech.brunobrito.gestorpessoal.dashboard.application;

import static tech.brunobrito.gestorpessoal.dashboard.application.DashboardService.money;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService.PeriodTotals;

/**
 * O Resumo por dia, semana ou mês (docs/architecture.md §10.21). Só lê, pelos serviços públicos de movimentações, os
 * mesmos números da visão geral (RN-17, RN-110); "hoje" é o do fuso do espaço (RN-80).
 */
@Service
public class SummaryService {

    private static final PeriodTotals NOTHING = new PeriodTotals(BigDecimal.ZERO, BigDecimal.ZERO);

    /** Os períodos do Resumo; a semana vai de segunda a domingo (decisão 156). */
    enum Period {
        DAY, WEEK, MONTH;

        Range around(LocalDate date) {
            return switch (this) {
                case DAY -> new Range(date, date);
                case WEEK -> {
                    LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                    yield new Range(monday, monday.plusDays(6));
                }
                case MONTH -> new Range(YearMonth.from(date).atDay(1), YearMonth.from(date).atEndOfMonth());
            };
        }
    }

    record Range(LocalDate from, LocalDate to) {
    }

    private final TransactionService transactions;
    private final TenantService tenantService;

    public SummaryService(TransactionService transactions, TenantService tenantService) {
        this.transactions = transactions;
        this.tenantService = tenantService;
    }

    /** O Resumo do período ({@code null} é o mês) que contém {@code date} ({@code null} é hoje). */
    @Transactional(readOnly = true)
    public SummaryResponse summary(String period, String date) {
        LocalDate today = tenantService.today(TenantContextHolder.require());
        Period kind = parsePeriod(period);
        Range current = kind.around(date == null ? today : parseDate(date));
        // O período anterior inteiro (decisão 155): o que contém a véspera do primeiro dia.
        Range previous = kind.around(current.from().minusDays(1));
        PeriodTotals totals = transactions.totalsBetween(current.from(), current.to());
        PeriodTotals before = transactions.totalsBetween(previous.from(), previous.to());
        Map<LocalDate, PeriodTotals> byDay = transactions.totalsByDay(current.from(), current.to());
        List<SummaryResponse.Day> days = new ArrayList<>();
        for (LocalDate day = current.from(); !day.isAfter(current.to()); day = day.plusDays(1)) {
            PeriodTotals sums = byDay.getOrDefault(day, NOTHING);
            days.add(new SummaryResponse.Day(day, money(sums.income()), money(sums.expense())));
        }
        return new SummaryResponse(kind.name(), current.from(), current.to(), today, money(totals.income()),
                money(totals.expense()), money(totals.income().subtract(totals.expense())),
                new SummaryResponse.Previous(previous.from(), previous.to(), money(before.income()),
                        money(before.expense())),
                days, DashboardService.sortedCategories(transactions.expensesByCategory(current.from(), current.to())));
    }

    private static Period parsePeriod(String period) {
        if (period == null) {
            return Period.MONTH;
        }
        try {
            return Period.valueOf(period);
        } catch (IllegalArgumentException ex) {
            throw DashboardException.invalidPeriod();
        }
    }

    private static LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException ex) {
            throw DashboardException.invalidDate();
        }
    }
}
