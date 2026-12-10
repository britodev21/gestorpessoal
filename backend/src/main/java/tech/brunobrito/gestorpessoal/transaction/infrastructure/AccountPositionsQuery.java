package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Saldo atual e saldo inicial de cada conta (RN-03), numa consulta só. As contas vão como array, e cada
 * uma usa o próprio corte: a data do seu saldo inicial não cancelado (no máximo um, pelo índice único).
 * Sem saldo inicial, todas as movimentações contam. Roda na transação de quem chama, com o RLS do tenant
 * ativo.
 */
@Repository
public class AccountPositionsQuery {

    /** Saldo da conta e o saldo inicial dela; os três últimos são nulos quando não há saldo inicial. */
    public record Position(BigDecimal balance, UUID openingId, BigDecimal openingAmount, LocalDate openingDate) {
    }

    private static final String SQL = """
            SELECT acc.id AS account_id,
                   o.id AS opening_id,
                   o.amount AS opening_amount,
                   o.transaction_date AS opening_date,
                   COALESCE((
                       SELECT SUM(CASE
                                  WHEN t.destination_account_id = acc.id THEN t.amount
                                  WHEN t.transaction_type IN ('INCOME', 'OPENING_BALANCE', 'REFUND', 'LOAN_DISBURSEMENT') THEN t.amount
                                  ELSE -t.amount
                              END)
                         FROM transactions t
                        WHERE (t.financial_account_id = acc.id OR t.destination_account_id = acc.id)
                          AND t.status = 'POSTED'
                          AND (o.transaction_date IS NULL OR t.transaction_date >= o.transaction_date)
                   ), 0) AS balance
              FROM unnest(?::uuid[]) AS acc (id)
              LEFT JOIN transactions o
                     ON o.financial_account_id = acc.id
                    AND o.transaction_type = 'OPENING_BALANCE'
                    AND o.status = 'POSTED'
            """;

    private final JdbcTemplate jdbc;

    public AccountPositionsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Toda conta pedida aparece no resultado; sem movimentações, saldo zero e sem saldo inicial. */
    public Map<UUID, Position> positions(Collection<UUID> accountIds) {
        Map<UUID, Position> positions = new HashMap<>();
        if (accountIds.isEmpty()) {
            return positions;
        }
        UUID[] ids = accountIds.toArray(UUID[]::new);
        jdbc.query(SQL, ps -> {
            Array idArray = ps.getConnection().createArrayOf("uuid", ids);
            ps.setArray(1, idArray);
        }, rs -> {
            BigDecimal openingAmount = rs.getBigDecimal("opening_amount");
            positions.put(rs.getObject("account_id", UUID.class), new Position(
                    scaled(rs.getBigDecimal("balance")),
                    rs.getObject("opening_id", UUID.class),
                    openingAmount == null ? null : scaled(openingAmount),
                    rs.getObject("opening_date", LocalDate.class)));
        });
        return positions;
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
