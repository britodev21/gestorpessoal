package tech.brunobrito.gestorpessoal.category.application;

import java.util.UUID;

/**
 * Uma categoria ativa para outros módulos sugerirem ou escolherem (a importação de extrato, §10.9). O tipo vem como
 * texto ({@code "INCOME"} ou {@code "EXPENSE"}) porque o enum é interno ao módulo de categorias.
 */
public record CategoryOption(UUID id, String name, String type) {
}
