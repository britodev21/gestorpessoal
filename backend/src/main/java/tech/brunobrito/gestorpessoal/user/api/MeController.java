package tech.brunobrito.gestorpessoal.user.api;

import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.tenant.application.TenantMembershipView;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.user.application.UserService;
import tech.brunobrito.gestorpessoal.user.application.UserView;

/** Dados do usuário autenticado. Não exige tenant. */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final UserService userService;
    private final TenantService tenantService;

    public MeController(UserService userService, TenantService tenantService) {
        this.userService = userService;
        this.tenantService = tenantService;
    }

    @GetMapping
    UserView me(@AuthenticationPrincipal Jwt jwt) {
        return userService.getUser(userId(jwt));
    }

    @GetMapping("/tenants")
    List<TenantMembershipView> myTenants(@AuthenticationPrincipal Jwt jwt) {
        return tenantService.listActiveTenantsForUser(userId(jwt));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
