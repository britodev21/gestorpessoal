package tech.brunobrito.gestorpessoal.shared.tenant;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Aplica o tenant na conexão da transação, com escopo de transação
 * ({@code set_config(..., true)}): o valor some no commit ou rollback e nunca vaza para outra
 * requisição que reaproveite a conexão do pool. Ver docs/architecture.md §6.2.
 */
@Component
public class TenantDatabaseContext {

    private static final String SET_TENANT_SQL = "select set_config('app.current_tenant', ?, true)";

    private final DataSource dataSource;

    public TenantDatabaseContext(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static void apply(Connection connection, UUID tenantId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SET_TENANT_SQL)) {
            statement.setString(1, tenantId.toString());
            statement.execute();
        }
    }

    /** Aplica o tenant na transação já aberta. Lança {@link IllegalStateException} sem transação ativa. */
    public void applyToCurrentTransaction(UUID tenantId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("O contexto do tenant só pode ser aplicado dentro de uma transação");
        }
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            apply(connection, tenantId);
        } catch (SQLException ex) {
            throw new IllegalStateException("Falha ao aplicar o contexto do tenant", ex);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }
}
