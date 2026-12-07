package tech.brunobrito.gestorpessoal.shared.tenant;

import java.util.UUID;

/**
 * Confere se o usuário tem vínculo ativo com um tenant ativo. Implementada pelo módulo
 * {@code tenant}; fica em {@code shared} para o filtro de requisição não depender de um módulo.
 */
public interface TenantAccessVerifier {

    boolean hasActiveAccess(UUID userId, UUID tenantId);
}
