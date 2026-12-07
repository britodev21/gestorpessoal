package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do cancelamento: o motivo é obrigatório (RN-08). */
public record CancelRequest(
        @NotBlank(message = "Informe o motivo.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String reason) {

    public CancelRequest {
        reason = reason == null ? null : reason.trim();
    }
}
