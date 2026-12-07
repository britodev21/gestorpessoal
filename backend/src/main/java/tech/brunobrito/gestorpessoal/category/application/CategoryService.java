package tech.brunobrito.gestorpessoal.category.application;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.infrastructure.CategoryRepository;

/** Interface pública do módulo de categorias. */
@Service
public class CategoryService {

    private final CategoryRepository repository;

    public CategoryService(CategoryRepository repository) {
        this.repository = repository;
    }

    /** Categorias do tenant ativo, por tipo e nome. O filtro do tenant vem do RLS. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return repository.findAll(Sort.by("type", "name")).stream().map(CategoryResponse::from).toList();
    }

    /** Copia as categorias padrão para o tenant (RN-60). Exige transação com o contexto do tenant aplicado. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int copyDefaultCategories(UUID tenantId) {
        return repository.copyDefaultsToTenant(tenantId);
    }
}
