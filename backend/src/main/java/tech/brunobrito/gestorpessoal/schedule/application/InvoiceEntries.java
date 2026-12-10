package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/**
 * O lançamento a pagar de cada fatura de cartão (RN-94), mantido pelo módulo de cartões: o valor acompanha o total
 * da fatura. Depende só do repositório e de {@link EntryBalances}, para não haver ciclo entre beans.
 */
@Service
public class InvoiceEntries {

    /** O lançamento da fatura e quanto já foi pago nele; {@code settled} = quitado por inteiro. */
    public record InvoicePayment(UUID entryId, BigDecimal paid, boolean settled) {
    }

    private final ScheduledEntryRepository entries;
    private final EntryBalances balances;
    private final Clock clock;

    public InvoiceEntries(ScheduledEntryRepository entries, EntryBalances balances, Clock clock) {
        this.entries = entries;
        this.balances = balances;
        this.clock = clock;
    }

    /**
     * O lançamento da fatura acompanha o total (RN-94), na transação de quem chama: trava o lançamento e o cria
     * quando a fatura ainda não tem um e o total é positivo; total zero sem nada pago o cancela, e um total positivo
     * o reabre. Quem chama garante que o total não fica abaixo do já pago (RN-97).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void follow(UUID userId, UUID invoiceId, String description, LocalDate dueDate, BigDecimal total) {
        Optional<ScheduledEntry> found = entries.findByInvoiceIdForUpdate(invoiceId);
        if (found.isEmpty()) {
            if (total.signum() > 0) {
                entries.save(ScheduledEntry.fromInvoice(TenantContextHolder.require(), userId, invoiceId, description,
                        total, dueDate));
            }
            return;
        }
        ScheduledEntry entry = found.get();
        BigDecimal paid = balances.paidAmounts(List.of(entry.getId())).get(entry.getId());
        // Sem pagamento, a fatura pode ficar com crédito (total negativo, RN-112): o lançamento é cancelado.
        if (total.compareTo(paid) < 0 && paid.signum() > 0) {
            throw new IllegalStateException("O total da fatura ficaria abaixo do já pago: " + invoiceId);
        }
        entry.followInvoice(total, paid, clock.instant());
    }

    /** O lançamento e o pago de cada fatura pedida; fatura sem lançamento fica de fora. */
    @Transactional(readOnly = true)
    public Map<UUID, InvoicePayment> paymentsOf(Collection<UUID> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return Map.of();
        }
        List<ScheduledEntry> found = entries.findByInvoiceIdIn(invoiceIds);
        Map<UUID, BigDecimal> paid = balances.paidAmounts(found.stream().map(ScheduledEntry::getId).toList());
        Map<UUID, InvoicePayment> payments = new HashMap<>();
        found.forEach(entry -> payments.put(entry.getInvoiceId(), new InvoicePayment(entry.getId(),
                paid.get(entry.getId()), entry.getStatus() == EntryStatus.PAID)));
        return payments;
    }

    /** Troca a descrição dos lançamentos das faturas pedidas, quando o cartão muda de nome. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void rename(Map<UUID, String> descriptionByInvoice) {
        if (descriptionByInvoice.isEmpty()) {
            return;
        }
        entries.findByInvoiceIdIn(descriptionByInvoice.keySet())
                .forEach(entry -> entry.rename(descriptionByInvoice.get(entry.getInvoiceId())));
    }
}
