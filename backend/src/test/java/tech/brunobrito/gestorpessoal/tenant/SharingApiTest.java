package tech.brunobrito.gestorpessoal.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;
import tech.brunobrito.gestorpessoal.tenant.application.InvitationNotifier;

/** Compartilhamento do espaço (docs/architecture.md §10.14, RN-120 a RN-125). */
class SharingApiTest extends IntegrationTest {

    private static final String MEMBERS = "/api/v1/members";
    private static final String INVITATIONS = "/api/v1/invitations";
    private static final String MY_INVITATIONS = "/api/v1/me/invitations";

    @MockitoBean
    InvitationNotifier notifier;

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private record Space(RegisteredUser owner, String tenant) {
    }

    private Space space(String ownerName) {
        RegisteredUser owner = registerUser(ownerName);
        return new Space(owner, tenantOf(owner));
    }

    private MvcTestResult invite(RegisteredUser by, String tenant, String email, String role) {
        return call(HttpMethod.POST, INVITATIONS, by, tenant, Map.of("email", email, "role", role));
    }

    /** O token do último link enviado para o e-mail (o fim de ".../convites/{token}"). */
    private String tokenSentTo(String email) {
        ArgumentCaptor<URI> link = ArgumentCaptor.forClass(URI.class);
        verify(notifier, atLeastOnce()).sendInvitation(eq(email), anyString(), anyString(), link.capture());
        String path = link.getValue().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private MvcTestResult accept(RegisteredUser user, String token) {
        return call(HttpMethod.POST, MY_INVITATIONS + "/accept", user, null, Map.of("token", token));
    }

    @Test
    void theInvitedPersonJoinsTheSpaceAndSeesItsData() {
        Space ana = space("Ana Dona");
        call(HttpMethod.POST, "/api/v1/accounts", ana.owner(), ana.tenant(), Map.of("name", "Banco da Ana", "type", "BANK"));
        RegisteredUser bruno = registerUser("Bruno Convidado");

        MvcTestResult invited = invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER");

        assertThat(invited).hasStatus(HttpStatus.CREATED);
        assertThat(invited).bodyJson().extractingPath("$.email").isEqualTo(bruno.email());
        assertThat(invited).bodyJson().extractingPath("$.role").isEqualTo("MEMBER");
        assertThat(invited).bodyJson().extractingPath("$.expiresAt").isEqualTo("2027-01-22T15:00:00Z");
        String token = tokenSentTo(bruno.email());
        assertThat(token).hasSizeGreaterThanOrEqualTo(43);

        MvcTestResult details = call(HttpMethod.POST, MY_INVITATIONS + "/lookup", bruno, null, Map.of("token", token));
        assertThat(details).bodyJson().extractingPath("$.tenantName").isEqualTo("Finanças de Ana");
        assertThat(details).bodyJson().extractingPath("$.inviterName").isEqualTo("Ana Dona");
        assertThat(details).bodyJson().extractingPath("$.role").isEqualTo("MEMBER");
        assertThat(details).bodyJson().extractingPath("$.forYou").isEqualTo(true);

        MvcTestResult accepted = accept(bruno, token);

        assertThat(accepted).hasStatus(HttpStatus.OK);
        assertThat(accepted).bodyJson().extractingPath("$.tenantId").isEqualTo(ana.tenant());
        assertThat(call(HttpMethod.GET, "/api/v1/me/tenants", bruno, null, null)).bodyJson()
                .extractingPath("$.length()").isEqualTo(2);
        assertThat(call(HttpMethod.GET, "/api/v1/accounts", bruno, ana.tenant(), null)).bodyJson()
                .extractingPath("$[0].name").isEqualTo("Banco da Ana");
        MvcTestResult members = call(HttpMethod.GET, MEMBERS, ana.owner(), ana.tenant(), null);
        assertThat(members).bodyJson().extractingPath("$.people[*].role").isEqualTo(List.of("OWNER", "MEMBER"));
        assertThat(members).bodyJson().extractingPath("$.people[0].you").isEqualTo(true);
        assertThat(members).bodyJson().extractingPath("$.pending.length()").isEqualTo(0);
    }

    @Test
    void onlyTheInvitedEmailAccepts() {
        Space ana = space("Ana Dona");
        RegisteredUser intruso = registerUser("Intruso");
        invite(ana.owner(), ana.tenant(), "carla@exemplo.com", "MEMBER");

        MvcTestResult result = accept(intruso, tokenSentTo("carla@exemplo.com"));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.detail")
                .isEqualTo("Este convite é para outro e-mail. Entre com a conta do e-mail convidado.");
    }

    @Test
    void expiredRevokedAndReplacedLinksAreRefused() {
        Space ana = space("Ana Dona");
        RegisteredUser bruno = registerUser("Bruno Convidado");
        String first = json(invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER"), "$.id");
        String firstToken = tokenSentTo(bruno.email());
        assertThat(call(HttpMethod.POST, INVITATIONS + "/" + first + "/resend", ana.owner(), ana.tenant(), null))
                .hasStatus(HttpStatus.OK);
        String secondToken = tokenSentTo(bruno.email());

        assertThat(accept(bruno, firstToken)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(call(HttpMethod.POST, INVITATIONS + "/" + first + "/revoke", ana.owner(), ana.tenant(), null))
                .hasStatus(HttpStatus.OK);
        MvcTestResult revoked = accept(bruno, secondToken);
        assertThat(revoked).hasStatus(HttpStatus.CONFLICT);
        assertThat(revoked).bodyJson().extractingPath("$.detail").isEqualTo("O convite foi cancelado.");

        invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER");
        String lateToken = tokenSentTo(bruno.email());
        clock.set(Instant.parse("2027-01-15T15:00:00Z").plus(Duration.ofDays(8)));
        RegisteredUser brunoLater = loginAgain(bruno);
        MvcTestResult expired = accept(brunoLater, lateToken);
        assertThat(expired).hasStatus(HttpStatus.CONFLICT);
        assertThat(expired).bodyJson().extractingPath("$.detail").isEqualTo("O convite venceu. Peça um novo.");
    }

    @Test
    void rolesDecideWhoManagesThePeople() {
        Space ana = space("Ana Dona");
        RegisteredUser bruno = registerUser("Bruno Convidado");
        invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER");
        accept(bruno, tokenSentTo(bruno.email()));
        String brunoMember = json(call(HttpMethod.GET, MEMBERS, ana.owner(), ana.tenant(), null), "$.people[1].id");

        MvcTestResult memberInvites = invite(bruno, ana.tenant(), "carla@exemplo.com", "MEMBER");
        assertThat(memberInvites).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(memberInvites).bodyJson().extractingPath("$.detail")
                .isEqualTo("Só o dono e os administradores gerenciam as pessoas do espaço.");

        assertThat(call(HttpMethod.PATCH, MEMBERS + "/" + brunoMember, ana.owner(), ana.tenant(), Map.of("role", "ADMIN")))
                .hasStatus(HttpStatus.OK);
        assertThat(invite(bruno, ana.tenant(), "carla@exemplo.com", "MEMBER")).hasStatus(HttpStatus.CREATED);
        assertThat(invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER")).hasStatus(HttpStatus.CONFLICT);

        MvcTestResult ownerLeaves = call(HttpMethod.POST, MEMBERS + "/leave", ana.owner(), ana.tenant(), null);
        assertThat(ownerLeaves).hasStatus(HttpStatus.CONFLICT);
        assertThat(ownerLeaves).bodyJson().extractingPath("$.detail").isEqualTo("O dono não sai do espaço.");

        assertThat(call(HttpMethod.POST, MEMBERS + "/" + brunoMember + "/remove", ana.owner(), ana.tenant(), null))
                .hasStatus(HttpStatus.OK);
        assertThat(call(HttpMethod.GET, "/api/v1/accounts", bruno, ana.tenant(), null)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aMemberCanLeave() {
        Space ana = space("Ana Dona");
        RegisteredUser bruno = registerUser("Bruno Convidado");
        invite(ana.owner(), ana.tenant(), bruno.email(), "MEMBER");
        accept(bruno, tokenSentTo(bruno.email()));

        assertThat(call(HttpMethod.POST, MEMBERS + "/leave", bruno, ana.tenant(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(call(HttpMethod.GET, "/api/v1/me/tenants", bruno, null, null)).bodyJson()
                .extractingPath("$.length()").isEqualTo(1);
    }
}
