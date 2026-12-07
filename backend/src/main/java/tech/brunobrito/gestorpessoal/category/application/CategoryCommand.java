package tech.brunobrito.gestorpessoal.category.application;

import tech.brunobrito.gestorpessoal.category.domain.CategoryType;

/** Dados de criação ou edição de uma categoria. */
public record CategoryCommand(String name, CategoryType type, String color, String icon) {
}
