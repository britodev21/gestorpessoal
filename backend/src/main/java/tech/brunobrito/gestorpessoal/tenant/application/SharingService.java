package tech.brunobrito.gestorpessoal.tenant.application;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantDatabaseContext;
import tech.brunobrito.gestorpessoal.tenant.domain.MemberStatus;
import tech.brunobrito.gestorpessoal.tenant.domain.Tenant;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantInvitation;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantMember;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantInvitationRepository;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantMemberRepository;
import tech.brunobrito.gestorpessoal.tenant.infrastructure.TenantRepository;
import tech.brunobrito.gestorpessoal.user.application.UserService;
import tech.brunobrito.gestorpessoal.user.application.UserView;
import tech.brunobrito.gestorpessoal.subscription.application.PlanService;
import tech.brunobrito.gestorpessoal.subscription.application.ProFeature;

/**
 * Compartilhamento do espaço: convites por e-mail, papéis, remover e sair (docs/architecture.md §10.14,
 * RN-120 a RN-125). As operações do espaço ativo usam o tenant da requisição; o aceite acontece sem espaço ativo.
 */
@Service
public class SharingService {

    static final Duration INVITATION_TTL = Duration.ofDays(7);
    private static final String INVITATION_PAGE = "/convites/{token}";
    private static final int TOKEN_BYTES = 32;
    private static final String MEMBER_ENTITY = "tenant_member";
    private static final String INVITATION_ENTITY = "tenant_invitation";
    private static final Set<TenantRole> MANAGERS = Set.of(TenantRole.OWNER, TenantRole.ADMIN);
    private static final Set<TenantRole> INVITABLE = Set.of(TenantRole.ADMIN, TenantRole.MEMBER);

    private final TenantRepository tenants;
    private final TenantMemberRepository members;
    private final TenantInvitationRepository invitations;
    private final UserService users;
    private final InvitationNotifier notifier;
    private final AuditLog auditLog;
    private final TenantDatabaseContext databaseContext;
    private final Clock clock;
    private final String frontendBaseUrl;
    private final SecureRandom random = new SecureRandom();

    private final PlanService plans;

    public SharingService(TenantRepository tenants, TenantMemberRepository members, TenantInvitationRepository invitations,
                          UserService users, InvitationNotifier notifier, AuditLog auditLog,
                          TenantDatabaseContext databaseContext, Clock clock,
                          @Value("${app.auth.frontend-base-url}") String frontendBaseUrl, PlanService plans) {
        this.plans = plans;
        this.tenants = tenants;
        this.members = members;
        this.invitations = invitations;
        this.users = users;
        this.notifier = notifier;
        this.auditLog = auditLog;
        this.databaseContext = databaseContext;
        this.clock = clock;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    /** As pessoas do espaço ativo (dono, administradores e membros) e, para quem gerencia, os convites pendentes. */
    @Transactional(readOnly = true)
    public SharingViews.Members list(UUID userId) {
        UUID tenantId = TenantContextHolder.require();
        TenantRole yourRole = roleOf(tenantId, userId);
        List<TenantMember> active = members.findByTenantIdAndStatusOrderByCreatedAtAscIdAsc(tenantId, MemberStatus.ACTIVE);
        Map<UUID, UserView> people = users.findUsers(active.stream().map(TenantMember::getUserId).toList());
        List<SharingViews.Person> persons = active.stream()
                .sorted(Comparator.comparing(TenantMember::getRole))
                .map(member -> person(member, people.get(member.getUserId()), userId))
                .toList();
        List<SharingViews.Invitation> pending = MANAGERS.contains(yourRole)
                ? invitations.findByTenantIdAndStatusOrderByCreatedAtAscIdAsc(tenantId, TenantInvitation.Status.PENDING)
                        .stream().map(this::invitation).toList()
                : List.of();
        return new SharingViews.Members(yourRole, persons, pending);
    }

    /** Convida por e-mail; um convite pendente para o mesmo e-mail é renovado com o papel novo (RN-120). */
    @Transactional
    public SharingViews.Invitation invite(UUID userId, String rawEmail, TenantRole role) {
        plans.requirePro(ProFeature.SHARING);
        UUID tenantId = TenantContextHolder.require();
        requireManager(tenantId, userId);
        if (role == null || !INVITABLE.contains(role)) {
            throw SharingException.invalidRole();
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        boolean alreadyMember = users.findByEmail(email)
                .flatMap(user -> members.findByTenantIdAndUserId(tenantId, user.id()))
                .filter(TenantMember::isActive).isPresent();
        if (alreadyMember) {
            throw SharingException.alreadyMember();
        }
        String token = newToken();
        Instant expiresAt = clock.instant().plus(INVITATION_TTL);
        TenantInvitation invitation = invitations
                .findByTenantIdAndEmailAndStatus(tenantId, email, TenantInvitation.Status.PENDING)
                .map(existing -> {
                    existing.renew(role, hash(token), userId, expiresAt);
                    return existing;
                })
                .orElseGet(() -> TenantInvitation.create(tenantId, email, role, hash(token), userId, expiresAt));
        try {
            invitation = invitations.saveAndFlush(invitation);
        } catch (DataIntegrityViolationException ex) {
            // convite simultâneo para o mesmo e-mail: o índice de pendentes decide
            throw SharingException.notPending();
        }
        auditLog.record(INVITATION_ENTITY, invitation.getId(), "INVITE", null,
                Map.of("email", email, "role", role.name()));
        send(invitation, token);
        return invitation(invitation);
    }

    /** Token e prazo novos; o link anterior deixa de valer (RN-122). */
    @Transactional
    public SharingViews.Invitation resend(UUID userId, UUID invitationId) {
        UUID tenantId = TenantContextHolder.require();
        requireManager(tenantId, userId);
        TenantInvitation invitation = pendingInvitation(tenantId, invitationId);
        String token = newToken();
        invitation.renew(invitation.getRole(), hash(token), userId, clock.instant().plus(INVITATION_TTL));
        invitations.flush();
        auditLog.record(INVITATION_ENTITY, invitation.getId(), "RESEND", null, Map.of("email", invitation.getEmail()));
        send(invitation, token);
        return invitation(invitation);
    }

    /** Cancela o convite: o link deixa de valer (RN-122). */
    @Transactional
    public SharingViews.Invitation revoke(UUID userId, UUID invitationId) {
        UUID tenantId = TenantContextHolder.require();
        requireManager(tenantId, userId);
        TenantInvitation invitation = pendingInvitation(tenantId, invitationId);
        invitation.revoke();
        auditLog.record(INVITATION_ENTITY, invitation.getId(), "REVOKE", null, Map.of("email", invitation.getEmail()));
        return invitation(invitation);
    }

    /** Só o dono troca o papel, e só entre administrador e membro (RN-123). */
    @Transactional
    public SharingViews.Person changeRole(UUID userId, UUID memberId, TenantRole role) {
        UUID tenantId = TenantContextHolder.require();
        if (roleOf(tenantId, userId) != TenantRole.OWNER) {
            throw SharingException.notOwner();
        }
        TenantMember member = activeMember(tenantId, memberId);
        if (member.getRole() == TenantRole.OWNER) {
            throw SharingException.ownerRoleFixed();
        }
        if (role == null || !INVITABLE.contains(role)) {
            throw SharingException.invalidRole();
        }
        TenantRole before = member.getRole();
        member.changeRole(role);
        auditLog.record(MEMBER_ENTITY, member.getId(), "CHANGE_ROLE", Map.of("role", before.name()),
                Map.of("role", role.name()));
        return person(member, users.getUser(member.getUserId()), userId);
    }

    /** O dono remove qualquer um menos a si; o administrador, só membros (RN-124). */
    @Transactional
    public SharingViews.Person remove(UUID userId, UUID memberId) {
        UUID tenantId = TenantContextHolder.require();
        TenantRole yourRole = requireManager(tenantId, userId);
        TenantMember member = activeMember(tenantId, memberId);
        if (member.getRole() == TenantRole.OWNER) {
            throw SharingException.ownerNotRemoved();
        }
        if (yourRole == TenantRole.ADMIN && member.getRole() != TenantRole.MEMBER) {
            throw SharingException.adminRemovesOnlyMembers();
        }
        member.remove();
        auditLog.record(MEMBER_ENTITY, member.getId(), "REMOVE", Map.of("status", "ACTIVE"), Map.of("status", "REMOVED"));
        return person(member, users.getUser(member.getUserId()), userId);
    }

    /** Qualquer um sai, menos o dono (RN-124). */
    @Transactional
    public void leave(UUID userId) {
        UUID tenantId = TenantContextHolder.require();
        TenantMember member = members.findByTenantIdAndUserId(tenantId, userId).filter(TenantMember::isActive)
                .orElseThrow(SharingException::memberNotFound);
        if (member.getRole() == TenantRole.OWNER) {
            throw SharingException.ownerStays();
        }
        member.remove();
        auditLog.record(MEMBER_ENTITY, member.getId(), "LEAVE", Map.of("status", "ACTIVE"), Map.of("status", "REMOVED"));
    }

    /** O convite do link, para a tela mostrar antes do aceite. */
    @Transactional(readOnly = true)
    public SharingViews.InvitationPreview lookup(UUID userId, String token) {
        TenantInvitation invitation = invitations.findByTokenHash(hash(token))
                .orElseThrow(SharingException::invitationNotFound);
        Tenant tenant = usableTenant(invitation);
        String inviter = users.getUser(invitation.getInvitedBy()).name();
        boolean forYou = users.getUser(userId).email().equals(invitation.getEmail());
        return new SharingViews.InvitationPreview(tenant.getName(), inviter, invitation.getRole(), invitation.getEmail(),
                invitation.getExpiresAt(), forYou);
    }

    /** Aceita com a conta do e-mail convidado; quem tinha saído volta com o papel do convite (RN-121). */
    @Transactional
    public TenantMembershipView accept(UUID userId, String token) {
        TenantInvitation invitation = invitations.findByTokenHashForUpdate(hash(token))
                .orElseThrow(SharingException::invitationNotFound);
        Tenant tenant = usableTenant(invitation);
        if (!users.getUser(userId).email().equals(invitation.getEmail())) {
            throw SharingException.otherEmail();
        }
        UUID tenantId = invitation.getTenantId();
        TenantMember member = members.findByTenantIdAndUserId(tenantId, userId)
                .map(existing -> {
                    if (!existing.isActive()) {
                        existing.rejoin(invitation.getRole());
                    }
                    return existing;
                })
                .orElseGet(() -> members.save(TenantMember.member(tenantId, userId, invitation.getRole())));
        invitation.accept(userId, clock.instant());
        members.flush();
        databaseContext.applyToCurrentTransaction(tenantId);
        TenantContextHolder.callInTenant(tenantId, () -> {
            auditLog.record(INVITATION_ENTITY, invitation.getId(), "ACCEPT", null,
                    Map.of("email", invitation.getEmail(), "role", member.getRole().name()));
            return null;
        });
        return new TenantMembershipView(tenantId, tenant.getName(), member.getRole(), tenant.getTimezone());
    }

    private Tenant usableTenant(TenantInvitation invitation) {
        switch (invitation.getStatus()) {
            case REVOKED -> throw SharingException.revoked();
            case ACCEPTED -> throw SharingException.used();
            case PENDING -> {
                if (invitation.isExpired(clock.instant())) {
                    throw SharingException.expired();
                }
            }
        }
        return tenants.findById(invitation.getTenantId()).filter(Tenant::isActive)
                .orElseThrow(SharingException::spaceClosed);
    }

    private TenantRole roleOf(UUID tenantId, UUID userId) {
        return members.findByTenantIdAndUserId(tenantId, userId).filter(TenantMember::isActive)
                .map(TenantMember::getRole)
                .orElseThrow(SharingException::notManager);
    }

    private TenantRole requireManager(UUID tenantId, UUID userId) {
        TenantRole role = roleOf(tenantId, userId);
        if (!MANAGERS.contains(role)) {
            throw SharingException.notManager();
        }
        return role;
    }

    private TenantMember activeMember(UUID tenantId, UUID memberId) {
        return members.findByIdAndTenantId(memberId, tenantId).filter(TenantMember::isActive)
                .orElseThrow(SharingException::memberNotFound);
    }

    private TenantInvitation pendingInvitation(UUID tenantId, UUID invitationId) {
        TenantInvitation invitation = invitations.findByIdAndTenantId(invitationId, tenantId)
                .orElseThrow(SharingException::invitationNotFound);
        if (!invitation.isPending()) {
            throw SharingException.notPending();
        }
        return invitation;
    }

    private void send(TenantInvitation invitation, String token) {
        String inviter = users.getUser(invitation.getInvitedBy()).name();
        String tenantName = tenants.findById(invitation.getTenantId()).map(Tenant::getName).orElseThrow();
        URI link = UriComponentsBuilder.fromUriString(frontendBaseUrl).path(INVITATION_PAGE).buildAndExpand(token).toUri();
        notifier.sendInvitation(invitation.getEmail(), inviter, tenantName, link);
    }

    private SharingViews.Person person(TenantMember member, UserView user, UUID you) {
        return new SharingViews.Person(member.getId(), member.getUserId(), user == null ? "" : user.name(),
                user == null ? "" : user.email(), member.getRole(), member.getUserId().equals(you));
    }

    private SharingViews.Invitation invitation(TenantInvitation invitation) {
        return new SharingViews.Invitation(invitation.getId(), invitation.getEmail(), invitation.getRole(),
                invitation.getExpiresAt(), invitation.isExpired(clock.instant()));
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível", ex);
        }
    }
}
