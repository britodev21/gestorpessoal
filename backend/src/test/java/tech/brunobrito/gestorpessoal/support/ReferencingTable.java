package tech.brunobrito.gestorpessoal.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.springframework.core.env.Environment;

/**
 * Tabela temporária de teste que referencia uma tabela do tenant por FK composta, criada pelo
 * dono do schema. Simula "algo usa este registro" antes de existirem as tabelas das próximas fases.
 */
public final class ReferencingTable implements AutoCloseable {

    private final String url;
    private final String user;
    private final String password;
    private final String table;

    private ReferencingTable(String url, String user, String password, String table) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.table = table;
    }

    /** Cria {@code test_refs_<tabela>} com FK {@code (tenant_id, ref_id) -> <tabela>(tenant_id, id)}. */
    public static ReferencingTable create(Environment env, String referencedTable) {
        ReferencingTable refs = new ReferencingTable(env.getRequiredProperty("DB_URL"),
                env.getRequiredProperty("DB_OWNER_USER"), env.getRequiredProperty("DB_OWNER_PASSWORD"),
                "test_refs_" + referencedTable);
        refs.execute("create table " + refs.table + " (tenant_id uuid not null, ref_id uuid not null, "
                + "foreign key (tenant_id, ref_id) references " + referencedTable + " (tenant_id, id))");
        return refs;
    }

    public void insert(UUID tenantId, UUID refId) {
        try (Connection connection = connect();
             PreparedStatement insert = connection.prepareStatement("insert into " + table + " values (?, ?)")) {
            insert.setObject(1, tenantId);
            insert.setObject(2, refId);
            insert.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public void close() {
        execute("drop table if exists " + table);
    }

    private void execute(String sql) {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }
}
