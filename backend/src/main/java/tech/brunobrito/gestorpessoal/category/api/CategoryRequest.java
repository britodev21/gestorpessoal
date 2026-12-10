package tech.brunobrito.gestorpessoal.category.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tech.brunobrito.gestorpessoal.category.application.CategoryCommand;
import tech.brunobrito.gestorpessoal.category.domain.CategoryType;

/** Corpo de criação e edição de categoria. {@code icon} é um nome de ícone do Lucide. */
public record CategoryRequest(
        @NotBlank(message = "Informe o nome.")
        @Size(max = 60, message = "Use no máximo 60 caracteres.")
        String name,

        @NotNull(message = "Escolha o tipo da categoria.")
        CategoryType type,

        @NotNull(message = "Escolha uma cor válida.")
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Escolha uma cor válida.")
        String color,

        @NotNull(message = "Escolha um ícone válido.")
        @Pattern(regexp = "^[a-z0-9-]{1,50}$", message = "Escolha um ícone válido.")
        String icon) {

    public CategoryRequest {
        name = name == null ? null : name.trim();
    }

    CategoryCommand toCommand() {
        return new CategoryCommand(name, type, color, icon);
    }
}
