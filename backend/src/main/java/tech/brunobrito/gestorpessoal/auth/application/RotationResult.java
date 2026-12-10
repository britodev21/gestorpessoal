package tech.brunobrito.gestorpessoal.auth.application;

import java.util.UUID;

public record RotationResult(UUID userId, IssuedRefreshToken next) {
}
