package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;

/** Alocações das quitações do tenant ativo (RLS). Só leitura e inserção. */
public interface PaymentAllocationRepository extends JpaRepository<PaymentAllocation, UUID> {

    List<PaymentAllocation> findByScheduledEntryIdIn(Collection<UUID> scheduledEntryIds);

    List<PaymentAllocation> findByTransactionIdIn(Collection<UUID> transactionIds);
}
