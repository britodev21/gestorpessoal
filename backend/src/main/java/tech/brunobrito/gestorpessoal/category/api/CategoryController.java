package tech.brunobrito.gestorpessoal.category.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.category.application.CategoryResponse;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;

/** Categorias do tenant ativo (docs/architecture.md §10.2). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping(CategoryController.BASE_PATH)
public class CategoryController {

    static final String BASE_PATH = "/api/v1/categories";

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    List<CategoryResponse> list() {
        return categoryService.listCategories();
    }

    @GetMapping("/{id}")
    CategoryResponse get(@PathVariable UUID id) {
        return categoryService.getCategory(id);
    }

    @PostMapping
    ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryRequest request) {
        CategoryResponse category = categoryService.createCategory(request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + category.id())).body(category);
    }

    @PutMapping("/{id}")
    CategoryResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
        return categoryService.updateCategory(id, request.toCommand());
    }

    @PostMapping("/{id}/archive")
    CategoryResponse archive(@PathVariable UUID id) {
        return categoryService.archiveCategory(id);
    }

    @PostMapping("/{id}/reactivate")
    CategoryResponse reactivate(@PathVariable UUID id) {
        return categoryService.reactivateCategory(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        categoryService.deleteCategory(id);
    }
}
