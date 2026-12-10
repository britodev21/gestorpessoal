package tech.brunobrito.gestorpessoal.tenant.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.tenant.application.SharingService;
import tech.brunobrito.gestorpessoal.tenant.application.SharingViews;
import tech.brunobrito.gestorpessoal.tenant.application.TenantMembershipView;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;

/**
 * Pessoas e convites do espaço ativo, e o aceite pelo link (docs/architecture.md §10.14). O aceite fica sob
 * {@code /me}, sem espaço ativo: quem aceita ainda não é membro.
 */
@RestController
public class SharingController {

    static final String MEMBERS = "/api/v1/members";
    static final String INVITATIONS = "/api/v1/invitations";
    static final String MY_INVITATIONS = "/api/v1/me/invitations";

    private final SharingService service;

    public SharingController(SharingService service) {
        this.service = service;
    }

    record InviteRequest(@NotBlank(message = "Informe o e-mail.") @Email(message = "Informe um e-mail válido.")
                         @Size(max = 255, message = "Use no máximo 255 caracteres.") String email,
                         @NotNull(message = "Escolha o papel.") TenantRole role) {
    }

    record RoleRequest(@NotNull(message = "Escolha o papel.") TenantRole role) {
    }

    record TokenRequest(@NotBlank(message = "Informe o convite.") @Size(max = 100) String token) {
    }

    private static UUID userOf(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    @GetMapping(MEMBERS)
    SharingViews.Members members(@AuthenticationPrincipal Jwt jwt) {
        return service.list(userOf(jwt));
    }

    @PatchMapping(MEMBERS + "/{id}")
    SharingViews.Person changeRole(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                   @Valid @RequestBody RoleRequest request) {
        return service.changeRole(userOf(jwt), id, request.role());
    }

    @PostMapping(MEMBERS + "/{id}/remove")
    SharingViews.Person remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.remove(userOf(jwt), id);
    }

    @PostMapping(MEMBERS + "/leave")
    ResponseEntity<Void> leave(@AuthenticationPrincipal Jwt jwt) {
        service.leave(userOf(jwt));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(INVITATIONS)
    ResponseEntity<SharingViews.Invitation> invite(@AuthenticationPrincipal Jwt jwt,
                                                   @Valid @RequestBody InviteRequest request) {
        SharingViews.Invitation invitation = service.invite(userOf(jwt), request.email(), request.role());
        return ResponseEntity.created(URI.create(INVITATIONS + "/" + invitation.id())).body(invitation);
    }

    @PostMapping(INVITATIONS + "/{id}/resend")
    SharingViews.Invitation resend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.resend(userOf(jwt), id);
    }

    @PostMapping(INVITATIONS + "/{id}/revoke")
    SharingViews.Invitation revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.revoke(userOf(jwt), id);
    }

    @PostMapping(MY_INVITATIONS + "/lookup")
    SharingViews.InvitationPreview lookup(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TokenRequest request) {
        return service.lookup(userOf(jwt), request.token());
    }

    @PostMapping(MY_INVITATIONS + "/accept")
    TenantMembershipView accept(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TokenRequest request) {
        return service.accept(userOf(jwt), request.token());
    }
}
