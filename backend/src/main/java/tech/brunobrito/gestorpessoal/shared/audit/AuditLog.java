package tech.brunobrito.gestorpessoal.shared.audit;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Grava em {@code audit_logs} as operações financeiras (RN-70), na mesma transação da operação.
 * O tenant vem do contexto; o usuário, do token de acesso da requisição (nulo em jobs).
 */
@Component
public class AuditLog {

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;

    public AuditLog(JdbcTemplate jdbc, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    /** Registra a operação com os valores antes e depois ({@code null} quando não se aplicam). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String entityType, UUID entityId, String action, Object before, Object after) {
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("before", before);
        changes.put("after", after);
        jdbc.update("""
                insert into audit_logs (tenant_id, user_id, action, entity_type, entity_id, changes)
                values (?, ?, ?, ?, ?, ?::jsonb)""",
                TenantContextHolder.require(), currentUserId(), action, entityType, entityId,
                jsonMapper.writeValueAsString(changes));
    }

    private static UUID currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt && jwt.getToken().getSubject() != null) {
            return UUID.fromString(jwt.getToken().getSubject());
        }
        return null;
    }
}
