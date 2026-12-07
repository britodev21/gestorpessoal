package tech.brunobrito.gestorpessoal.shared.tenant;

import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Gerenciador de transações JPA que, no início de cada transação, aplica no banco o tenant
 * de {@link TenantContextHolder}. Sem tenant definido, nada é aplicado e as políticas de RLS
 * devolvem zero linhas (falha fechada).
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    public TenantAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        Optional<UUID> tenantId = TenantContextHolder.current();
        if (tenantId.isEmpty()) {
            return;
        }
        DataSource dataSource = getDataSource();
        try {
            if (dataSource == null) {
                throw new IllegalStateException("JpaTransactionManager sem DataSource: impossível aplicar o tenant");
            }
            Connection connection = DataSourceUtils.getConnection(dataSource);
            try {
                TenantDatabaseContext.apply(connection, tenantId.get());
            } finally {
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        } catch (SQLException | RuntimeException ex) {
            // A transação já foi aberta por super.doBegin: desfaz e libera os recursos da thread,
            // senão a próxima transação desta thread participaria de uma transação quebrada.
            rollbackQuietly();
            doCleanupAfterCompletion(transaction);
            throw new CannotCreateTransactionException("Falha ao aplicar o contexto do tenant", ex);
        }
    }

    private void rollbackQuietly() {
        Object resource = TransactionSynchronizationManager.getResource(obtainEntityManagerFactory());
        if (resource instanceof EntityManagerHolder holder && holder.getEntityManager().getTransaction().isActive()) {
            try {
                holder.getEntityManager().getTransaction().rollback();
            } catch (RuntimeException ignored) {
                // a exceção original é a relevante
            }
        }
    }
}
