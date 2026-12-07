package tech.brunobrito.gestorpessoal.user.application;

import java.util.UUID;

/** Dados para conferir a senha no login. {@code active} é falso para usuários bloqueados. */
public record UserCredentials(UUID id, String name, String email, String passwordHash, boolean active) {
}
