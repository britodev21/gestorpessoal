package tech.brunobrito.gestorpessoal.category.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.category.domain.CategoryType;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio das categorias (docs/architecture.md §10.2, RN-02, RN-62). */
public class CategoryException extends ApiException {

    private CategoryException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    private static CategoryException of(HttpStatus status, String title, String detail) {
        return new CategoryException(status, title, detail, Map.of());
    }

    static CategoryException notFound() {
        return of(HttpStatus.NOT_FOUND, "Categoria não encontrada", "A categoria não existe ou foi excluída.");
    }

    static CategoryException duplicateName(CategoryType type) {
        String message = "Já existe uma categoria de " + (type == CategoryType.INCOME ? "receita" : "despesa")
                + " com esse nome.";
        return new CategoryException(HttpStatus.CONFLICT, "Nome já usado", message, Map.of("name", message));
    }

    static CategoryException archived() {
        return of(HttpStatus.CONFLICT, "Categoria arquivada", "Reative a categoria para editá-la.");
    }

    static CategoryException typeInUse() {
        return new CategoryException(HttpStatus.CONFLICT, "Categoria em uso",
                "O tipo de uma categoria com movimentações não pode mudar.",
                Map.of("type", "Esta categoria já tem movimentações; o tipo não pode mudar."));
    }

    static CategoryException inUse() {
        return of(HttpStatus.CONFLICT, "Categoria em uso", "Esta categoria já está em uso. Arquive-a em vez de excluir.");
    }
}
