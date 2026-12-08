package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceRule;

/**
 * Insere a ocorrência de uma regra como lançamento previsto, ignorando a que já existe (RN-22): a unicidade
 * {@code (recurrence_rule_id, recurrence_date)} vale até para ocorrência cancelada e para duas gerações ao
 * mesmo tempo. Roda na transação de quem chama, com o tenant dela (RLS).
 */
@Repository
public class RecurrenceOccurrences {

    private final JdbcTemplate jdbc;

    public RecurrenceOccurrences(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Copia direção, descrição, valor, categoria e conta prevista da regra, com vencimento na data (RN-20). */
    public boolean insert(RecurrenceRule rule, LocalDate date) {
        return jdbc.update("""
                insert into scheduled_entries (tenant_id, direction, source_type, description, amount, due_date,
                    category_id, financial_account_id, recurrence_rule_id, recurrence_date, created_by)
                values (?, ?, 'RECURRENCE', ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (recurrence_rule_id, recurrence_date) where recurrence_rule_id is not null do nothing""",
                rule.getTenantId(), rule.getDirection().name(), rule.getDescription(), rule.getAmount(), date,
                rule.getCategoryId(), rule.getAccountId(), rule.getId(), date, rule.getCreatedBy()) == 1;
    }
}
