package tech.brunobrito.gestorpessoal.auth.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "Informe seu nome.")
        @Size(max = 100, message = "Use no máximo 100 caracteres.")
        String name,
        @NotBlank(message = "Informe o e-mail.")
        @Email(message = "E-mail inválido.")
        @Size(max = 254, message = "E-mail longo demais.")
        String email,
        @NotBlank(message = "Informe a senha.")
        String password,
        // Fuso do aparelho (IANA, ex.: "America/Campo_Grande"); opcional. Inválido vira o padrão (RN-60).
        String timezone) {

    /** Espaços nas pontas do e-mail são removidos antes da validação (RN-63). */
    public RegisterRequest {
        email = email == null ? null : email.trim();
    }
}
