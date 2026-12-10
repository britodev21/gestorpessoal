package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;

/** Filtros da lista de lançamentos previstos (docs/architecture.md §10.4). O tenant vem do RLS. */
public final class EntrySpecifications {

    /** Situação pedida na lista; {@code null} não filtra. */
    public enum Situation { OPEN, OVERDUE, PAID, CANCELED }

    private EntrySpecifications() {
    }

    /**
     * Lançamentos da direção, na situação pedida, com vencimento entre {@code from} e {@code to} (inclusive)
     * e, se informadas, da categoria e da conta prevista. Atrasado = em aberto e vencido antes de
     * {@code today} (RN-12).
     */
    public static Specification<ScheduledEntry> matching(EntryDirection direction, Situation situation,
                                                         LocalDate today, LocalDate from, LocalDate to,
                                                         UUID categoryId, UUID accountId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("direction"), direction));
            if (situation != null) {
                switch (situation) {
                    case OPEN -> predicates.add(root.get("status").in(EntryStatus.PENDING, EntryStatus.PARTIALLY_PAID));
                    case OVERDUE -> {
                        predicates.add(root.get("status").in(EntryStatus.PENDING, EntryStatus.PARTIALLY_PAID));
                        predicates.add(cb.lessThan(root.get("dueDate"), today));
                    }
                    case PAID -> predicates.add(cb.equal(root.get("status"), EntryStatus.PAID));
                    case CANCELED -> predicates.add(cb.equal(root.get("status"), EntryStatus.CANCELED));
                }
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("dueDate"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("dueDate"), to));
            }
            if (categoryId != null) {
                predicates.add(cb.equal(root.get("categoryId"), categoryId));
            }
            if (accountId != null) {
                predicates.add(cb.equal(root.get("accountId"), accountId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
