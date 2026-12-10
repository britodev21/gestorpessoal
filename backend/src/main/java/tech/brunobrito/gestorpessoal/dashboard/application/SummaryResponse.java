package tech.brunobrito.gestorpessoal.dashboard.application;

import java.time.LocalDate;
import java.util.List;

/**
 * O Resumo de um período (docs/architecture.md §10.21). Valores em string decimal; {@code days} traz todos os dias
 * de {@code from} a {@code to}, com zero nos dias sem movimentação; {@code categories} vem da maior para a menor.
 */
public record SummaryResponse(String period, LocalDate from, LocalDate to, LocalDate today, String income,
                              String expense, String result, Previous previous, List<Day> days,
                              List<DashboardResponse.CategoryAmount> categories) {

    /** O período anterior inteiro, com o que a variação compara (decisão 155). */
    public record Previous(LocalDate from, LocalDate to, String income, String expense) {
    }

    public record Day(LocalDate date, String income, String expense) {
    }
}
