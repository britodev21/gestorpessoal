package tech.brunobrito.gestorpessoal.dashboard.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.application.EntryResponse;

/**
 * Os números da visão geral do mês atual (docs/architecture.md §10.7, RN-40, RN-42). Valores em string decimal;
 * {@code month} e os meses do fluxo como "aaaa-mm".
 */
public record DashboardResponse(String month, LocalDate today, String balance, String openInvoices, String income,
                                String expense, Overdue overdue, Split next7, Split next30, LocalDate projectedDate,
                                String projectedBalance, List<CategoryAmount> expensesByCategory,
                                List<MonthFlow> monthlyFlow, List<EntryResponse> upcoming) {

    /** Quantos lançamentos e quanto falta deles. */
    public record Count(int count, String amount) {
    }

    /** Os atrasados a pagar e a receber. */
    public record Overdue(Count payable, Count receivable) {
    }

    /** Restante a pagar e a receber num período. */
    public record Split(String payable, String receivable) {
    }

    public record CategoryAmount(UUID categoryId, String amount) {
    }

    public record MonthFlow(String month, String income, String expense) {
    }
}
