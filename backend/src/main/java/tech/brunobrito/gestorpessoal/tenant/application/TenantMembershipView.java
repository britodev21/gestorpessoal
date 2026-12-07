package tech.brunobrito.gestorpessoal.tenant.application;

import java.util.UUID;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;

/** Espaço em que o usuário tem vínculo ativo; {@code timezone} define o "hoje" do espaço (RN-80). */
public record TenantMembershipView(UUID tenantId, String name, TenantRole role, String timezone) {
}
