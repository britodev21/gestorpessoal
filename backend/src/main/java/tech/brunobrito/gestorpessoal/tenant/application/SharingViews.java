package tech.brunobrito.gestorpessoal.tenant.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tech.brunobrito.gestorpessoal.tenant.domain.TenantRole;

/** Respostas do compartilhamento (docs/architecture.md §10.14). */
public final class SharingViews {

    private SharingViews() {
    }

    /** Uma pessoa do espaço; {@code you} marca a linha de quem pede. */
    public record Person(UUID id, UUID userId, String name, String email, TenantRole role, boolean you) {
    }

    /** Um convite pendente; {@code expired} quando o prazo passou sem aceite (pode ser reenviado). */
    public record Invitation(UUID id, String email, TenantRole role, Instant expiresAt, boolean expired) {
    }

    /** As pessoas e, para dono e administradores, os convites pendentes. */
    public record Members(TenantRole yourRole, List<Person> people, List<Invitation> pending) {
    }

    /** O que a tela do link mostra antes do aceite; {@code forYou} diz se o e-mail é o de quem está logado. */
    public record InvitationPreview(String tenantName, String inviterName, TenantRole role, String email,
                                    Instant expiresAt, boolean forYou) {
    }
}
