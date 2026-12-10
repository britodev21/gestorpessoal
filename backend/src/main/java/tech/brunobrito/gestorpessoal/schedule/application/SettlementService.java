package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.EntrySourceType;
import tech.brunobrito.gestorpessoal.schedule.domain.PaymentAllocation;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.PaymentAllocationRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.transaction.application.SettlementTransaction;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionResponse;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;

/** Registrar quitação: uma movimentação que paga ou recebe um ou mais lançamentos previstos (RN-15). */
@Service
public class SettlementService {

    private final ScheduledEntryRepository entries;
    private final PaymentAllocationRepository allocations;
    private final EntryBalances balances;
    private final TransactionService transactionService;
    private final CardInvoices cardInvoices;

    public SettlementService(ScheduledEntryRepository entries, PaymentAllocationRepository allocations,
                             EntryBalances balances, TransactionService transactionService,
                             CardInvoices cardInvoices) {
        this.entries = entries;
        this.allocations = allocations;
        this.balances = balances;
        this.transactionService = transactionService;
        this.cardInvoices = cardInvoices;
    }

    /**
     * Tudo numa transação de banco: trava os lançamentos (em ordem de id), confere cada alocação, cria a
     * movimentação (que trava a conta), grava as alocações e recalcula a situação dos lançamentos (RN-11).
     * Duas quitações ao mesmo tempo no mesmo lançamento esperam a vez, e a soma nunca passa do valor dele.
     */
    @Transactional
    public TransactionResponse settle(UUID userId, SettlementCommand command) {
        UUID tenantId = TenantContextHolder.require();
        List<SettlementCommand.Allocation> requested = command.allocations();
        Set<UUID> ids = requested.stream().map(SettlementCommand.Allocation::scheduledEntryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, ScheduledEntry> locked = entries.findAllByIdInForUpdate(ids).stream()
                .collect(Collectors.toMap(ScheduledEntry::getId, Function.identity()));
        EntryDirection direction = validate(requested, locked);

        List<Map<String, Object>> audit = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (SettlementCommand.Allocation allocation : requested) {
            total = total.add(scaled(allocation.amount())).add(orZero(allocation.interestAmount()))
                    .subtract(orZero(allocation.discountAmount()));
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("scheduledEntryId", allocation.scheduledEntryId());
            values.put("amount", EntryResponse.money(allocation.amount()));
            values.put("interestAmount", EntryResponse.money(orZero(allocation.interestAmount())));
            values.put("discountAmount", EntryResponse.money(orZero(allocation.discountAmount())));
            audit.add(values);
        }
        UUID transactionId = transactionService.createSettlement(userId, new SettlementTransaction(
                direction == EntryDirection.IN, command.accountId(), cardAccountOf(locked.values()), total,
                command.date(), command.description(), command.paymentMethod(), command.notes(), audit));
        allocations.saveAllAndFlush(requested.stream().map(allocation -> PaymentAllocation.create(tenantId,
                transactionId, allocation.scheduledEntryId(), scaled(allocation.amount()),
                orZero(allocation.interestAmount()), orZero(allocation.discountAmount()))).toList());
        balances.recalculate(locked.values());
        return transactionService.getTransaction(transactionId);
    }

    /** A conta do cartão, quando a quitação é de uma fatura (RN-96); nula nas outras. */
    private UUID cardAccountOf(Collection<ScheduledEntry> lockedEntries) {
        return lockedEntries.stream()
                .filter(entry -> entry.getSourceType() == EntrySourceType.INVOICE)
                .findFirst()
                .map(entry -> cardInvoices.cardsOf(List.of(entry.getInvoiceId())).get(entry.getInvoiceId()).accountId())
                .orElse(null);
    }

    /**
     * Confere as alocações e devolve a direção comum. Todos os problemas vão juntos num 400, no campo de
     * cada alocação ({@code allocations[i].…}).
     */
    private EntryDirection validate(List<SettlementCommand.Allocation> requested, Map<UUID, ScheduledEntry> locked) {
        Map<String, String> errors = new LinkedHashMap<>();
        Map<UUID, BigDecimal> paid = balances.paidAmounts(locked.keySet());
        Set<UUID> seen = new HashSet<>();
        EntryDirection direction = null;
        for (int i = 0; i < requested.size(); i++) {
            SettlementCommand.Allocation allocation = requested.get(i);
            String field = "allocations[" + i + "].";
            ScheduledEntry entry = locked.get(allocation.scheduledEntryId());
            if (!seen.add(allocation.scheduledEntryId())) {
                errors.put(field + "scheduledEntryId", "Lançamento repetido.");
            } else if (entry == null) {
                errors.put(field + "scheduledEntryId", "Lançamento não encontrado.");
            } else if (!entry.isOpen()) {
                errors.put(field + "scheduledEntryId", "Este lançamento não está em aberto.");
            } else {
                if (direction == null) {
                    direction = entry.getDirection();
                } else if (direction != entry.getDirection()) {
                    errors.put(field + "scheduledEntryId", "Os lançamentos precisam ser da mesma direção.");
                }
                BigDecimal remaining = entry.getAmount().subtract(paid.get(entry.getId()));
                if (scaled(allocation.amount()).compareTo(remaining) > 0) {
                    errors.put(field + "amount", "O valor passa do que falta quitar.");
                }
            }
            if (orZero(allocation.discountAmount()).compareTo(scaled(allocation.amount())) >= 0) {
                errors.put(field + "discountAmount", "O desconto deve ser menor que o valor quitado.");
            }
            if (entry != null && entry.getSourceType() == EntrySourceType.INVOICE) {
                checkInvoice(allocation, field, requested.size(), errors);
            }
        }
        if (!errors.isEmpty()) {
            throw ScheduleException.invalid(errors);
        }
        return direction;
    }

    /** A fatura é paga sozinha, sem juros nem desconto (decisão 78); juros e multa do banco são uma despesa. */
    private static void checkInvoice(SettlementCommand.Allocation allocation, String field, int allocationCount,
                                     Map<String, String> errors) {
        if (allocationCount > 1) {
            errors.put(field + "scheduledEntryId", "A fatura é paga sozinha, sem outros lançamentos.");
        }
        if (orZero(allocation.interestAmount()).signum() > 0) {
            errors.put(field + "interestAmount", "A fatura não tem juros aqui. Lance juros e multa como uma despesa.");
        }
        if (orZero(allocation.discountAmount()).signum() > 0) {
            errors.put(field + "discountAmount", "A fatura não tem desconto.");
        }
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2) : scaled(value);
    }
}
