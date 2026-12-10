package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;
import java.math.BigDecimal;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/** Soma de receitas e de despesas das movimentações que atendem a um filtro, numa consulta só. */
@Repository
public class TransactionTotalsQuery {

    /** Totais de receitas e despesas; sem movimentações, zero. */
    public record Sums(BigDecimal income, BigDecimal expense) {
    }

    private final EntityManager entityManager;

    public TransactionTotalsQuery(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public Sums sum(Specification<FinancialTransaction> specification) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<FinancialTransaction> root = query.from(FinancialTransaction.class);
        // O estorno desconta da despesa (RN-110): a despesa do período é líquida dos estornos.
        Expression<BigDecimal> netExpense = cb.<BigDecimal>selectCase()
                .when(cb.equal(root.get("type"), TransactionType.EXPENSE), root.<BigDecimal>get("amount"))
                .when(cb.equal(root.get("type"), TransactionType.REFUND), cb.neg(root.<BigDecimal>get("amount")))
                .otherwise(BigDecimal.ZERO);
        query.multiselect(cb.sum(amountWhen(cb, root, TransactionType.INCOME)), cb.sum(netExpense));
        query.where(specification.toPredicate(root, query, cb));
        Tuple result = entityManager.createQuery(query).getSingleResult();
        return new Sums(orZero(result.get(0, BigDecimal.class)), orZero(result.get(1, BigDecimal.class)));
    }

    private static Expression<BigDecimal> amountWhen(CriteriaBuilder cb, Root<FinancialTransaction> root,
                                                     TransactionType type) {
        return cb.<BigDecimal>selectCase()
                .when(cb.equal(root.get("type"), type), root.<BigDecimal>get("amount"))
                .otherwise(BigDecimal.ZERO);
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
