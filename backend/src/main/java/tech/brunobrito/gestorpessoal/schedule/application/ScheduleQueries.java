package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.application.CategoryUsage;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.InstallmentPlanRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.PaymentAllocationRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.RecurrenceRuleRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.transaction.application.SettlementAllocation;
import tech.brunobrito.gestorpessoal.transaction.application.Settlements;

/**
 * O que outros módulos precisam saber dos lançamentos previstos: se uma categoria está em uso (RN-02) e o
 * que cada quitação quitou (RN-09, RN-15 a RN-17). Não depende de {@link ScheduleService} nem do serviço de
 * movimentações, para que quem o usa não forme ciclo entre beans.
 */
@Service
public class ScheduleQueries implements CategoryUsage, Settlements {

    private final ScheduledEntryRepository entries;
    private final PaymentAllocationRepository allocations;
    private final EntryBalances balances;
    private final RecurrenceRuleRepository rules;
    private final InstallmentPlanRepository plans;

    public ScheduleQueries(ScheduledEntryRepository entries, PaymentAllocationRepository allocations,
                           EntryBalances balances, RecurrenceRuleRepository rules, InstallmentPlanRepository plans) {
        this.entries = entries;
        this.allocations = allocations;
        this.balances = balances;
        this.rules = rules;
        this.plans = plans;
    }

    /**
     * Trava os lançamentos da quitação cancelada (em ordem de id) e recalcula a situação deles (RN-16). Roda
     * na transação do cancelamento, depois que a movimentação foi gravada como cancelada.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void settlementCanceled(UUID transactionId) {
        List<UUID> entryIds = allocations.findByTransactionIdIn(List.of(transactionId)).stream()
                .map(PaymentAllocation::getScheduledEntryId).toList();
        if (!entryIds.isEmpty()) {
            balances.recalculate(entries.findAllByIdInForUpdate(entryIds));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> settlingCategory(UUID categoryId) {
        return allocations.findTransactionIdsByEntryCategory(categoryId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> categoryCash(Collection<UUID> transactionIds, UUID categoryId) {
        Map<UUID, BigDecimal> cash = new HashMap<>();
        if (!transactionIds.isEmpty()) {
            allocations.findByTransactionIdInAndEntryCategory(transactionIds, categoryId)
                    .forEach(a -> cash.merge(a.getTransactionId(), a.cash(), BigDecimal::add));
        }
        return cash;
    }

    /**
     * Uma categoria usada por algum lançamento previsto, regra ou parcelamento, mesmo cancelado ou encerrado,
     * não muda de tipo (RN-02).
     */
    @Override
    @Transactional(readOnly = true)
    public boolean isUsed(UUID categoryId) {
        return entries.existsByCategoryId(categoryId) || rules.existsByCategoryId(categoryId)
                || plans.existsByCategoryId(categoryId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<SettlementAllocation>> allocationsOf(Collection<UUID> transactionIds) {
        if (transactionIds.isEmpty()) {
            return Map.of();
        }
        List<PaymentAllocation> found = allocations.findByTransactionIdIn(transactionIds);
        Map<UUID, ScheduledEntry> entriesById = entries.findAllById(
                        found.stream().map(PaymentAllocation::getScheduledEntryId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(ScheduledEntry::getId, Function.identity()));
        Map<UUID, List<SettlementAllocation>> byTransaction = new HashMap<>();
        for (PaymentAllocation allocation : found) {
            ScheduledEntry entry = entriesById.get(allocation.getScheduledEntryId());
            byTransaction.computeIfAbsent(allocation.getTransactionId(), id -> new java.util.ArrayList<>())
                    .add(new SettlementAllocation(allocation.getScheduledEntryId(), entry.getDescription(),
                            entry.getCategoryId(), allocation.getAmount(), allocation.getInterestAmount(),
                            allocation.getDiscountAmount()));
        }
        return byTransaction;
    }
}
