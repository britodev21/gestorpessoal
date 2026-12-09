package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;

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

    public InvoiceEntries(ScheduledEntryRepository entries, EntryBalances balances) {
        this.entries = entries;
        this.balances = balances;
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
