package tech.brunobrito.gestorpessoal.transaction.application;

import java.util.List;

/**
 * Uma página da lista de movimentações, com os totais de receitas e despesas não canceladas de todas as
 * páginas do filtro (docs/architecture.md §10.3). Transferências não entram nos totais (RN-05).
 */
public record TransactionPage(List<TransactionResponse> items, int page, int size, long totalItems, int totalPages,
                              Totals totals) {

    public record Totals(String income, String expense) {
    }
}
