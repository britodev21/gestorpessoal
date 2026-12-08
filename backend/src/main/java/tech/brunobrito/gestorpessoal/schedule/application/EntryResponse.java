package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;

/**
 * Lançamento previsto como a API devolve (docs/architecture.md §10.4). {@code status} é a situação
 * efetiva: {@code OVERDUE} quando está em aberto e venceu antes de hoje (RN-12). {@code settlements} só vem
 * no GET de um lançamento.
 */
public record EntryResponse(UUID id, EntryDirection direction, String status, String description, String amount,
                            String paidAmount, String remainingAmount, LocalDate issueDate, LocalDate dueDate,
                            UUID categoryId, UUID accountId, String notes, Instant canceledAt, String cancelReason,
                            List<EntrySettlement> settlements) {

    static final String OVERDUE = "OVERDUE";

    static EntryResponse from(ScheduledEntry entry, BigDecimal paid, LocalDate today, List<EntrySettlement> settlements) {
        boolean canceled = entry.getStatus() == EntryStatus.CANCELED;
        BigDecimal remaining = canceled ? BigDecimal.ZERO : entry.getAmount().subtract(paid);
        return new EntryResponse(entry.getId(), entry.getDirection(), effectiveStatus(entry, today),
                entry.getDescription(), money(entry.getAmount()), money(paid), money(remaining), entry.getIssueDate(),
                entry.getDueDate(), entry.getCategoryId(), entry.getAccountId(), entry.getNotes(), entry.getCanceledAt(),
                entry.getCancelReason(), settlements);
    }

    /** Em aberto e vencido antes de hoje → atrasado; senão, a situação gravada (RN-12). */
    static String effectiveStatus(ScheduledEntry entry, LocalDate today) {
        return entry.isOpen() && entry.getDueDate().isBefore(today) ? OVERDUE : entry.getStatus().name();
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
