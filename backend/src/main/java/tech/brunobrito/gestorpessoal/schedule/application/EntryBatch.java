package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;

/**
 * Mudanças em lote nos lançamentos de uma regra ou de um parcelamento, cada lançamento com a própria auditoria,
 * como se a pessoa tivesse mudado um por um (RN-70). Quem chama já travou os lançamentos.
 */
@Component
class EntryBatch {

    private final AuditLog auditLog;
    private final Clock clock;

    EntryBatch(AuditLog auditLog, Clock clock) {
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /** Cancela com o motivo, como {@link ScheduleService#cancelEntry} (RN-13). */
    @Transactional(propagation = Propagation.MANDATORY)
    void cancel(Collection<ScheduledEntry> lockedEntries, String reason) {
        for (ScheduledEntry entry : lockedEntries) {
            String before = entry.getStatus().name();
            entry.cancel(clock.instant(), reason);
            auditLog.record(ScheduleService.ENTITY_TYPE, entry.getId(), "CANCEL", Map.of("status", before),
                    Map.of("status", EntryStatus.CANCELED.name(), "cancelReason", reason));
        }
    }

    /** Copia descrição, valor, categoria e conta prevista da regra; vencimento e o resto ficam (RN-25). */
    @Transactional(propagation = Propagation.MANDATORY)
    void apply(Collection<ScheduledEntry> lockedEntries, String description, BigDecimal amount, UUID categoryId,
               UUID accountId) {
        for (ScheduledEntry entry : lockedEntries) {
            Map<String, Object> before = ScheduleService.snapshot(entry);
            entry.update(description, amount, entry.getDueDate(), entry.getIssueDate(), categoryId, accountId,
                    entry.getNotes());
            auditLog.record(ScheduleService.ENTITY_TYPE, entry.getId(), "UPDATE", before,
                    ScheduleService.snapshot(entry));
        }
    }
}
