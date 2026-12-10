package tech.brunobrito.gestorpessoal.tenant.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantAccessVerifier;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantDatabaseContext;
import tech.brunobrito.gestorpessoal.tenant.domain.Tenant;
import tech.brunobrito.gestorpessoal.tenant.domain.MemberStatus;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantMember;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantStatus;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantMemberRepository;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantRepository;

/** Interface pública do módulo de espaços financeiros. */
@Service
public class TenantService implements TenantAccessVerifier {

    private static final String PERSONAL_PREFIX = "Finanças de ";
    private static final int NAME_MAX = 100;

    private final TenantRepository tenantRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantDatabaseContext tenantDatabaseContext;
    private final CategoryService categoryService;
    private final Clock clock;

    public TenantService(TenantRepository tenantRepository, TenantMemberRepository memberRepository,
                         TenantDatabaseContext tenantDatabaseContext, CategoryService categoryService,
                         Clock clock) {
        this.tenantRepository = tenantRepository;
        this.memberRepository = memberRepository;
        this.tenantDatabaseContext = tenantDatabaseContext;
        this.categoryService = categoryService;
        this.clock = clock;
    }

    /**
     * Cria o espaço financeiro pessoal do usuário: tenant "Finanças de {primeiro nome}" no fuso do
     * aparelho ({@code timezone}; desconhecido ou ausente → padrão), vínculo OWNER e cópia das categorias
     * padrão (RN-60). Roda dentro da transação do cadastro.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public TenantSummary createPersonalTenant(UUID ownerUserId, String ownerName, String timezone) {
        Tenant tenant = tenantRepository.save(Tenant.create(personalTenantName(ownerName), timezone));
        memberRepository.save(TenantMember.owner(tenant.getId(), ownerUserId));
        tenantRepository.flush();
        tenantDatabaseContext.applyToCurrentTransaction(tenant.getId());
        categoryService.copyDefaultCategories(tenant.getId());
        return new TenantSummary(tenant.getId(), tenant.getName());
    }

    /** Espaços em que o usuário tem vínculo ativo e que estão ativos, ordenados por nome. */
    @Transactional(readOnly = true)
    public List<TenantMembershipView> listActiveTenantsForUser(UUID userId) {
        List<TenantMember> memberships = memberRepository.findByUserIdAndStatus(userId, MemberStatus.ACTIVE);
        Map<UUID, Tenant> tenants = tenantRepository.findAllById(memberships.stream().map(TenantMember::getTenantId).toList())
                .stream().filter(Tenant::isActive).collect(Collectors.toMap(Tenant::getId, Function.identity()));
        return memberships.stream()
                .filter(member -> tenants.containsKey(member.getTenantId()))
                .map(member -> {
                    Tenant tenant = tenants.get(member.getTenantId());
                    return new TenantMembershipView(member.getTenantId(), tenant.getName(), member.getRole(),
                            tenant.getTimezone());
                })
                .sorted(Comparator.comparing(TenantMembershipView::name))
                .toList();
    }

    /** Papel do usuário no tenant, se o vínculo e o tenant estiverem ativos (RN-61). */
    @Transactional(readOnly = true)
    public Optional<TenantRole> findActiveRole(UUID userId, UUID tenantId) {
        boolean tenantActive = tenantRepository.findById(tenantId).map(Tenant::isActive).orElse(false);
        if (!tenantActive) {
            return Optional.empty();
        }
        return memberRepository.findByTenantIdAndUserId(tenantId, userId)
                .filter(TenantMember::isActive)
                .map(TenantMember::getRole);
    }

    /** Ids de todos os espaços ativos, para os jobs que percorrem um espaço por vez (RN-24). */
    @Transactional(readOnly = true)
    public List<UUID> activeTenantIds() {
        return tenantRepository.findIdsByStatus(TenantStatus.ACTIVE);
    }

    /** As pessoas com vínculo ativo no espaço (os avisos, RN-130). */
    @Transactional(readOnly = true)
    public List<UUID> activeMemberIds(UUID tenantId) {
        return memberRepository.findByTenantIdAndStatusOrderByCreatedAtAscIdAsc(tenantId, MemberStatus.ACTIVE).stream()
                .map(TenantMember::getUserId).toList();
    }

    /** Se a pessoa é a dona ativa do espaço (só ela assina e cancela o plano, RN-143). */
    @Transactional(readOnly = true)
    public boolean isOwner(UUID userId, UUID tenantId) {
        return findActiveRole(userId, tenantId).filter(role -> role == TenantRole.OWNER).isPresent();
    }

    /** Quando o espaço foi criado (o teste do Pro conta daí, RN-140). */
    @Transactional(readOnly = true)
    public Instant createdAt(UUID tenantId) {
        return tenantRepository.findById(tenantId).map(Tenant::getCreatedAt)
                .orElseThrow(() -> new IllegalStateException("Tenant inexistente: " + tenantId));
    }

    /** O nome do espaço. */
    @Transactional(readOnly = true)
    public String tenantName(UUID tenantId) {
        return tenantRepository.findById(tenantId).map(Tenant::getName)
                .orElseThrow(() -> new IllegalStateException("Tenant inexistente: " + tenantId));
    }

    /** A data de hoje no fuso do tenant (RN-80). */
    @Transactional(readOnly = true)
    public LocalDate today(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalStateException("Tenant inexistente: " + tenantId));
        return LocalDate.ofInstant(clock.instant(), ZoneId.of(tenant.getTimezone()));
    }

    @Override
    public boolean hasActiveAccess(UUID userId, UUID tenantId) {
        return findActiveRole(userId, tenantId).isPresent();
    }

    static String personalTenantName(String ownerName) {
        String firstName = ownerName.trim().split("\\s+")[0];
        String name = PERSONAL_PREFIX + firstName;
        return name.length() <= NAME_MAX ? name : name.substring(0, NAME_MAX);
    }
}
