package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/** Filtros da lista de movimentações como {@link Specification}; parâmetros nulos não filtram. */
public final class TransactionSpecifications {

    private TransactionSpecifications() {
    }

    public static Specification<FinancialTransaction> matching(LocalDate from, LocalDate to, UUID accountId,
                                                               UUID categoryId, TransactionType type,
                                                               boolean includeCanceled) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("date"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("date"), to));
            }
            if (accountId != null) {
                predicates.add(cb.or(cb.equal(root.get("accountId"), accountId),
                        cb.equal(root.get("destinationAccountId"), accountId)));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (!includeCanceled) {
                predicates.add(cb.equal(root.get("status"), TransactionStatus.POSTED));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
