package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.Installment;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.InstallmentRepository;

/**
 * Monta as respostas de lançamentos previstos de uma vez: o já quitado de cada um (RN-11) e a parcela de onde
 * veio, com poucas consultas por lista. Depende só de {@link EntryBalances} e dos repositórios deste módulo.
 */
@Service
public class EntryViews {

    private final EntryBalances balances;
    private final InstallmentRepository installments;

    public EntryViews(EntryBalances balances, InstallmentRepository installments) {
        this.balances = balances;
        this.installments = installments;
    }

    /** Os lançamentos na mesma ordem, sem as quitações. */
    @Transactional(readOnly = true)
    public List<EntryResponse> of(List<ScheduledEntry> entries, LocalDate today) {
        Map<UUID, BigDecimal> paid = balances.paidAmounts(entries.stream().map(ScheduledEntry::getId).toList());
        Map<UUID, Installment> origins = installmentsOf(entries);
        return entries.stream()
                .map(entry -> EntryResponse.from(entry, paid.get(entry.getId()), today, null,
                        entry.getInstallmentId() == null ? null : origins.get(entry.getInstallmentId())))
                .toList();
    }

    /** Um lançamento, com as quitações quando {@code settlements} não é nulo. */
    @Transactional(readOnly = true)
    public EntryResponse one(ScheduledEntry entry, LocalDate today, List<EntrySettlement> settlements) {
        BigDecimal paid = balances.paidAmounts(List.of(entry.getId())).get(entry.getId());
        Installment origin = entry.getInstallmentId() == null ? null
                : installments.findById(entry.getInstallmentId()).orElse(null);
        return EntryResponse.from(entry, paid, today, settlements, origin);
    }

    private Map<UUID, Installment> installmentsOf(Collection<ScheduledEntry> entries) {
        List<UUID> ids = entries.stream().map(ScheduledEntry::getInstallmentId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return installments.findAllById(ids).stream()
                .collect(Collectors.toMap(Installment::getId, Function.identity()));
    }
}
