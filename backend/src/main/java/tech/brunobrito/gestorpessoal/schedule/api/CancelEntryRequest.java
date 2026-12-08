package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do cancelamento de lançamento previsto: o motivo é obrigatório (RN-13). */
public record CancelEntryRequest(
        @NotBlank(message = "Informe o motivo.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String reason) {

    public CancelEntryRequest {
        reason = reason == null ? null : reason.trim();
    }
}
