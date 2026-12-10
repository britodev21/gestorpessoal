package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do cancelamento de um parcelamento: o motivo é obrigatório (RN-35). */
public record CancelPlanRequest(
        @NotBlank(message = "Informe o motivo.")
        @Size(max = 255, message = "Use no máximo 255 caracteres.")
        String reason) {

    public CancelPlanRequest {
        reason = reason == null ? null : reason.trim();
    }
}
