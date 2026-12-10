package tech.brunobrito.gestorpessoal.auth.application;

import java.time.Instant;
import java.util.UUID;

/** Refresh token recém-emitido. {@code rawToken} só existe aqui e no cookie; o banco guarda o hash. */
public record IssuedRefreshToken(UUID id, String rawToken, Instant expiresAt) {
}
