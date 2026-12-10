package tech.brunobrito.gestorpessoal.card.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.card.domain.Invoice;

/** Faturas do tenant ativo: o filtro vem do RLS. */
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    List<Invoice> findByCreditCardIdOrderByReferenceMonthDesc(UUID creditCardId);

    Optional<Invoice> findByCreditCardIdAndReferenceMonth(UUID creditCardId, LocalDate referenceMonth);

    List<Invoice> findByCreditCardIdAndReferenceMonthIn(UUID creditCardId, Collection<LocalDate> referenceMonths);

    /** Lê as faturas travando as linhas, em ordem de id, para duas operações nunca travarem em ordens opostas. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id in :ids order by i.id")
    List<Invoice> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);
}
