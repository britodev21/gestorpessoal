package tech.brunobrito.gestorpessoal.auth.api;

import jakarta.validation.constraints.NotBlank;

public record ResetPasswordRequest(
        @NotBlank(message = "Link inválido.") String token,
        @NotBlank(message = "Informe a nova senha.") String newPassword) {
}
