package tech.brunobrito.gestorpessoal.user.application;

import java.util.UUID;

public record UserView(UUID id, String name, String email) {
}
