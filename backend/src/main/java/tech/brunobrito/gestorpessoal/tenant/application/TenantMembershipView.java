package tech.brunobrito.gestorpessoal.tenant.application;

import java.util.UUID;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;

public record TenantMembershipView(UUID tenantId, String name, TenantRole role) {
}
