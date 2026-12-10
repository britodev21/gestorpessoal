package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.List;

/**
 * Uma página da lista de lançamentos previstos, com os totais da direção: o que falta dos que estão em
 * aberto e, deles, dos atrasados (docs/architecture.md §10.4).
 */
public record EntryPage(List<EntryResponse> items, int page, int size, long totalItems, int totalPages,
                        Totals totals) {

    public record Totals(String open, String overdue) {
    }
}
