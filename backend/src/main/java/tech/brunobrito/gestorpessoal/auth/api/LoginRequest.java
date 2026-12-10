package tech.brunobrito.gestorpessoal.auth.api;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Informe o e-mail.") String email,
        @NotBlank(message = "Informe a senha.") String password) {

    public LoginRequest {
        email = email == null ? null : email.trim();
    }
}
