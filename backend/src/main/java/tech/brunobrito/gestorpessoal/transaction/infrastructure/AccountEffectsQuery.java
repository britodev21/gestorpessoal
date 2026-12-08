package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Efeito líquido das movimentações em cada conta (RN-03), numa consulta só: as contas e as datas de
 * corte vão como arrays e cruzam com {@code transactions}. Roda na transação de quem chama, com o RLS
 * do tenant ativo.
 */
@Repository
public class AccountEffectsQuery {

    private static final String SQL = """
            SELECT acc.id AS account_id,
                   COALESCE(SUM(CASE
                       WHEN t.destination_account_id = acc.id THEN t.amount
                       WHEN t.transaction_type IN ('INCOME', 'OPENING_BALANCE') THEN t.amount
                       ELSE -t.amount
                   END), 0) AS net
            FROM unnest(?::uuid[], ?::date[]) AS acc (id, since)
            LEFT JOIN transactions t
                   ON (t.financial_account_id = acc.id OR t.destination_account_id = acc.id)
                  AND t.status = 'POSTED'
                  AND t.transaction_date >= acc.since
            GROUP BY acc.id
            """;

    private final JdbcTemplate jdbc;

    public AccountEffectsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<UUID, BigDecimal> netEffects(Map<UUID, LocalDate> sinceByAccount) {
        Map<UUID, BigDecimal> effects = new HashMap<>();
        if (sinceByAccount.isEmpty()) {
            return effects;
        }
        UUID[] ids = sinceByAccount.keySet().toArray(UUID[]::new);
        Date[] dates = new Date[ids.length];
        for (int i = 0; i < ids.length; i++) {
            dates[i] = Date.valueOf(sinceByAccount.get(ids[i]));
        }
        jdbc.query(SQL, ps -> {
            Connection connection = ps.getConnection();
            Array idArray = connection.createArrayOf("uuid", ids);
            Array dateArray = connection.createArrayOf("date", dates);
            ps.setArray(1, idArray);
            ps.setArray(2, dateArray);
        }, rs -> {
            effects.put(rs.getObject("account_id", UUID.class),
                    rs.getBigDecimal("net").setScale(2, RoundingMode.HALF_UP));
        });
        return effects;
    }
}
