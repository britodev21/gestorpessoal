package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;

/** Alocações das quitações do tenant ativo (RLS). Só leitura e inserção. */
public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, UUID> {

    List<PaymentAllocation> findByScheduledEntryIdIn(Collection<UUID> scheduledEntryIds);

    List<PaymentAllocation> findByTransactionIdIn(Collection<UUID> transactionIds);

    /** As movimentações (quitações) com alguma alocação num lançamento da categoria (RN-17). */
    @Query("select a.transactionId from PaymentAllocation a, ScheduledEntry e "
            + "where e.id = a.scheduledEntryId and e.categoryId = :categoryId")
    Set<UUID> findTransactionIdsByEntryCategory(@Param("categoryId") UUID categoryId);

    /** As alocações dessas movimentações em lançamentos da categoria (RN-17). */
    @Query("select a from PaymentAllocation a, ScheduledEntry e "
            + "where e.id = a.scheduledEntryId and e.categoryId = :categoryId and a.transactionId in :ids")
    List<PaymentAllocation> findByTransactionIdInAndEntryCategory(@Param("ids") Collection<UUID> transactionIds,
                                                                  @Param("categoryId") UUID categoryId);
}
