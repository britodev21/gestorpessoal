package tech.brunobrito.gestorpessoal.category.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.domain.Category;
import tech.brunobrito.gestorpessoal.category.infrastructure.CategoryRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/** Interface pública do módulo de categorias. Todas as operações valem para o tenant ativo (RLS). */
@Service
public class CategoryService {

    static final String ENTITY_TYPE = "CATEGORY";

    private final CategoryRepository repository;
    private final AuditLog auditLog;
    /** Quem usa categorias (movimentações, lançamentos previstos); "em uso" vale se qualquer um usar. */
    private final List<CategoryUsage> usages;

    public CategoryService(CategoryRepository repository, AuditLog auditLog, List<CategoryUsage> usages) {
        this.repository = repository;
        this.auditLog = auditLog;
        this.usages = usages;
    }

    /** Categorias do tenant ativo (ativas e arquivadas), por tipo e nome. O filtro do tenant vem do RLS. */
    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return repository.findAll(Sort.by("type", "name")).stream().map(CategoryResponse::from).toList();
    }

    /** As categorias ativas do tenant, por tipo e nome. */
    @Transactional(readOnly = true)
    public List<CategoryOption> activeOptions() {
        return repository.findAll(Sort.by("type", "name")).stream()
                .filter(category -> category.isActive())
                .map(category -> new CategoryOption(category.getId(), category.getName(), category.getType().name()))
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse getCategory(UUID id) {
        return CategoryResponse.from(find(id));
    }

    @Transactional
    public CategoryResponse createCategory(CategoryCommand command) {
        if (repository.existsByTypeAndNameIgnoreCase(command.type(), command.name())) {
            throw CategoryException.duplicateName(command.type());
        }
        Category category = Category.create(TenantContextHolder.require(), command.name(), command.type(),
                command.color(), command.icon());
        repository.save(category);
        flushOrDuplicateName(command);
        return CategoryResponse.from(category);
    }

    /** Substitui os dados da categoria. O tipo de uma categoria em uso não muda (RN-02). */
    @Transactional
    public CategoryResponse updateCategory(UUID id, CategoryCommand command) {
        Category category = findForUpdate(id);
        if (!category.isActive()) {
            throw CategoryException.archived();
        }
        if (command.type() != category.getType() && usages.stream().anyMatch(usage -> usage.isUsed(id))) {
            throw CategoryException.typeInUse();
        }
        if (repository.existsByTypeAndNameIgnoreCaseAndIdNot(command.type(), command.name(), id)) {
            throw CategoryException.duplicateName(command.type());
        }
        category.update(command.name(), command.type(), command.color(), command.icon());
        flushOrDuplicateName(command);
        return CategoryResponse.from(category);
    }

    /** Arquiva a categoria (RN-02). Arquivar uma categoria já arquivada não muda nada. */
    @Transactional
    public CategoryResponse archiveCategory(UUID id) {
        Category category = findForUpdate(id);
        if (category.isActive()) {
            category.archive();
            auditLog.record(ENTITY_TYPE, id, "ARCHIVE", Map.of("active", true), Map.of("active", false));
        }
        return CategoryResponse.from(category);
    }

    @Transactional
    public CategoryResponse reactivateCategory(UUID id) {
        Category category = findForUpdate(id);
        if (!category.isActive()) {
            category.reactivate();
            auditLog.record(ENTITY_TYPE, id, "REACTIVATE", Map.of("active", false), Map.of("active", true));
        }
        return CategoryResponse.from(category);
    }

    /** Exclui a categoria enquanto nada a referencia; as FKs recusam o resto (RN-02). */
    @Transactional
    public void deleteCategory(UUID id) {
        Category category = findForUpdate(id);
        Map<String, Object> snapshot = snapshot(category);
        repository.delete(category);
        try {
            repository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw CategoryException.inUse();
        }
        auditLog.record(ENTITY_TYPE, id, "DELETE", snapshot, null);
    }

    /**
     * Categoria para uma movimentação: tipo e se está ativa; vazio se não existe no tenant (RN-06, RN-62).
     * Trava a linha em modo compartilhado até o fim da transação de quem chama, para que uma mudança de
     * tipo, um arquivamento ou uma exclusão em andamento termine antes da checagem (RN-02).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<CategorySummary> findForMovement(UUID id) {
        return repository.findByIdForShare(id)
                .map(category -> new CategorySummary(category.getId(), category.getType().name(), category.isActive()));
    }

    /** Copia as categorias padrão para o tenant (RN-60). Exige transação com o contexto do tenant aplicado. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int copyDefaultCategories(UUID tenantId) {
        return repository.copyDefaultsToTenant(tenantId);
    }

    private Category find(UUID id) {
        return repository.findById(id).orElseThrow(CategoryException::notFound);
    }

    /** Para alterar: trava a linha, para que cliques duplos e abas paralelas decidam um de cada vez. */
    private Category findForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(CategoryException::notFound);
    }

    /** Grava agora para que o índice único de nome responda dentro deste método (corrida entre requisições). */
    private void flushOrDuplicateName(CategoryCommand command) {
        try {
            repository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw CategoryException.duplicateName(command.type());
        }
    }

    private static Map<String, Object> snapshot(Category category) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", category.getName());
        values.put("type", category.getType().name());
        values.put("color", category.getColor());
        values.put("icon", category.getIcon());
        values.put("active", category.isActive());
        return values;
    }
}
