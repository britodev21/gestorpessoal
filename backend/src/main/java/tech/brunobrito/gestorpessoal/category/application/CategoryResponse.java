package tech.brunobrito.gestorpessoal.category.application;

import java.util.UUID;
import tech.brunobrito.gestorpessoal.category.domain.Category;
import tech.brunobrito.gestorpessoal.category.domain.CategoryType;

public record CategoryResponse(UUID id, String name, CategoryType type, String color, String icon, boolean active) {

    static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getType(), category.getColor(),
                category.getIcon(), category.isActive());
    }
}
