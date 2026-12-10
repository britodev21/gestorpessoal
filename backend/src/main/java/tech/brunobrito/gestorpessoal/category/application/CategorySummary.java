package tech.brunobrito.gestorpessoal.category.application;

import java.util.UUID;

/**
 * O que outros módulos precisam saber de uma categoria para usá-la numa movimentação. O tipo vem como
 * texto ({@code "INCOME"} ou {@code "EXPENSE"}) porque o enum é interno ao módulo de categorias.
 */
public record CategorySummary(UUID id, String type, boolean active) {
}
