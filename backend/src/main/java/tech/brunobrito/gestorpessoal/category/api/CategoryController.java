package tech.brunobrito.gestorpessoal.category.api;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.category.application.CategoryResponse;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;

/** Exige o header X-Tenant-Id (TenantContextFilter). */
@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    List<CategoryResponse> list() {
        return categoryService.listCategories();
    }
}
