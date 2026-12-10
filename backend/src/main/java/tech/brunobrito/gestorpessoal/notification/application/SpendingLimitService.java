package tech.brunobrito.gestorpessoal.notification.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.application.CategoryOption;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.notification.domain.SpendingLimit;
import tech.brunobrito.gestorpessoal.notification.infrastructure.SpendingLimitRepository;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/** Os limites de gasto do mês do espaço, com o gasto atual (RN-134). */
@Service
public class SpendingLimitService {

    private static final String EXPENSE = "EXPENSE";

    private final SpendingLimitRepository limits;
    private final CategoryService categories;
    private final TransactionService transactions;
    private final TenantService tenants;

    private final PlanService plans;

    public SpendingLimitService(SpendingLimitRepository limits, CategoryService categories,
                                TransactionService transactions, TenantService tenants, PlanService plans) {
        this.plans = plans;
        this.limits = limits;
        this.categories = categories;
        this.transactions = transactions;
        this.tenants = tenants;
    }

    /** O total do mês primeiro, depois os de categoria na ordem em que foram criados. */
    @Transactional(readOnly = true)
    public List<NotificationViews.Limit> list() {
        Spending spending = spendingThisMonth();
        return limits.findAllByOrderByCreatedAtAscIdAsc().stream()
                .sorted(Comparator.comparing((SpendingLimit limit) -> limit.getCategoryId() != null))
                .map(limit -> view(limit, spending))
                .toList();
    }

    @Transactional
    public NotificationViews.Limit create(UUID categoryId, BigDecimal amount) {
        plans.requirePro(ProFeature.NOTIFICATIONS);
        requirePositive(amount);
        if (categoryId == null) {
            if (limits.existsByCategoryIdIsNull()) throw NotificationException.totalExists();
        } else {
            requireExpenseCategory(categoryId);
            if (limits.existsByCategoryId(categoryId)) throw NotificationException.categoryExists();
        }
        SpendingLimit limit;
        try {
            limit = limits.saveAndFlush(SpendingLimit.create(TenantContextHolder.require(), categoryId,
                    amount.setScale(2, RoundingMode.HALF_UP)));
        } catch (DataIntegrityViolationException ex) {
            throw categoryId == null ? NotificationException.totalExists() : NotificationException.categoryExists();
        }
        return view(limit, spendingThisMonth());
    }

    @Transactional
    public NotificationViews.Limit update(UUID id, BigDecimal amount) {
        requirePositive(amount);
        SpendingLimit limit = limits.findById(id).orElseThrow(NotificationException::limitNotFound);
        limit.changeAmount(amount.setScale(2, RoundingMode.HALF_UP));
        return view(limit, spendingThisMonth());
    }

    @Transactional
    public void delete(UUID id) {
        limits.delete(limits.findById(id).orElseThrow(NotificationException::limitNotFound));
    }

    /** As despesas do mês (as mesmas do dashboard) e os nomes das categorias ativas. */
    record Spending(YearMonth month, BigDecimal total, Map<UUID, BigDecimal> byCategory, Map<UUID, String> names) {

        BigDecimal of(UUID categoryId) {
            return categoryId == null ? total : byCategory.getOrDefault(categoryId, BigDecimal.ZERO);
        }
    }

    Spending spendingThisMonth() {
        YearMonth month = YearMonth.from(tenants.today(TenantContextHolder.require()));
        BigDecimal total = transactions.totalsBetween(month.atDay(1), month.atEndOfMonth()).expense();
        Map<UUID, BigDecimal> byCategory = transactions.expensesByCategory(month.atDay(1), month.atEndOfMonth());
        Map<UUID, String> names = categories.activeOptions().stream()
                .collect(Collectors.toMap(CategoryOption::id, CategoryOption::name, (a, b) -> a));
        return new Spending(month, total, byCategory, names);
    }

    /** Quanto do limite já foi gasto, em porcentagem inteira, arredondada para baixo. */
    static int percent(BigDecimal spent, BigDecimal amount) {
        return spent.multiply(BigDecimal.valueOf(100)).divide(amount, 0, RoundingMode.DOWN).intValue();
    }

    static String nameOf(SpendingLimit limit, Spending spending) {
        if (limit.getCategoryId() == null) return null;
        return spending.names().getOrDefault(limit.getCategoryId(), "Categoria arquivada");
    }

    private NotificationViews.Limit view(SpendingLimit limit, Spending spending) {
        BigDecimal spent = spending.of(limit.getCategoryId());
        return new NotificationViews.Limit(limit.getId(), limit.getCategoryId(), nameOf(limit, spending),
                money(limit.getAmount()), money(spent), percent(spent, limit.getAmount()));
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw NotificationException.invalid(Map.of("amount", "O valor deve ser maior que zero."));
        }
    }

    private void requireExpenseCategory(UUID categoryId) {
        boolean expense = categories.activeOptions().stream()
                .anyMatch(option -> option.id().equals(categoryId) && EXPENSE.equals(option.type()));
        if (!expense) {
            throw NotificationException.invalid(Map.of("categoryId", "Escolha uma categoria de despesa."));
        }
    }
}
