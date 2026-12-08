package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.PaymentAllocationRepository;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionQueries;

/**
 * Quanto de cada lançamento previsto já foi quitado e a situação gravada que decorre disso (RN-11). Só conta
 * a alocação cuja movimentação não foi cancelada (RN-16). Depende só dos repositórios deste módulo e das
 * consultas de movimentações, para ser usado por todos os lados sem ciclo entre beans.
 */
@Service
public class EntryBalances {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final PaymentAllocationRepository allocations;
    private final TransactionQueries transactions;

    public EntryBalances(PaymentAllocationRepository allocations, TransactionQueries transactions) {
        this.allocations = allocations;
        this.transactions = transactions;
    }

    /** Valor já quitado de cada lançamento pedido (zero se nada); todo id pedido aparece. */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> paidAmounts(Collection<UUID> entryIds) {
        Map<UUID, BigDecimal> paid = new HashMap<>();
        entryIds.forEach(id -> paid.put(id, ZERO));
        if (entryIds.isEmpty()) {
            return paid;
        }
        List<PaymentAllocation> found = allocations.findByScheduledEntryIdIn(entryIds);
        Set<UUID> posted = transactions.postedAmong(
                found.stream().map(PaymentAllocation::getTransactionId).collect(Collectors.toSet()));
        for (PaymentAllocation allocation : found) {
            if (posted.contains(allocation.getTransactionId())) {
                paid.merge(allocation.getScheduledEntryId(), allocation.getAmount(), BigDecimal::add);
            }
        }
        return paid;
    }

    /**
     * Recalcula a situação gravada dos lançamentos (RN-11). Quem chama já os travou ({@code FOR UPDATE}) e
     * já gravou (flush) as quitações que mudaram.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recalculate(Collection<ScheduledEntry> lockedEntries) {
        Map<UUID, BigDecimal> paid = paidAmounts(lockedEntries.stream().map(ScheduledEntry::getId).toList());
        lockedEntries.forEach(entry -> entry.applyPaid(paid.get(entry.getId())));
    }
}
