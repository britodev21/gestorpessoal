package tech.brunobrito.gestorpessoal.tenant.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantDatabaseContext;
import tech.brunobrito.gestorpessoal.tenant.domain.Tenant;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantMember;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantMemberRepository;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantRepository;

/** Interface pública do módulo de espaços financeiros. */
@Service
public class TenantService {

    private static final String PERSONAL_PREFIX = "Finanças de ";
    private static final int NAME_MAX = 100;

    private final TenantRepository tenantRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantDatabaseContext tenantDatabaseContext;
    private final CategoryService categoryService;

    public TenantService(TenantRepository tenantRepository, TenantMemberRepository memberRepository,
                         TenantDatabaseContext tenantDatabaseContext, CategoryService categoryService) {
        this.tenantRepository = tenantRepository;
        this.memberRepository = memberRepository;
        this.tenantDatabaseContext = tenantDatabaseContext;
        this.categoryService = categoryService;
    }

    /**
     * Cria o espaço financeiro pessoal do usuário: tenant "Finanças de {primeiro nome}", vínculo
     * OWNER e cópia das categorias padrão (RN-60). Roda dentro da transação do cadastro.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TenantSummary createPersonalTenant(UUID ownerUserId, String ownerName) {
        Tenant tenant = tenantRepository.save(Tenant.create(personalTenantName(ownerName)));
        memberRepository.save(TenantMember.owner(tenant.getId(), ownerUserId));
        tenantRepository.flush();
        tenantDatabaseContext.applyToCurrentTransaction(tenant.getId());
        categoryService.copyDefaultCategories(tenant.getId());
        return new TenantSummary(tenant.getId(), tenant.getName());
    }

    static String personalTenantName(String ownerName) {
        String firstName = ownerName.trim().split("\\s+")[0];
        String name = PERSONAL_PREFIX + firstName;
        return name.length() <= NAME_MAX ? name : name.substring(0, NAME_MAX);
    }
}
