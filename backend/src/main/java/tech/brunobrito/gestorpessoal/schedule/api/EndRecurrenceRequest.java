package tech.brunobrito.gestorpessoal.schedule.api;

/** Corpo de "Encerrar recorrência" (RN-26). {@code cancelPending} ausente é não: os lançamentos ficam. */
public record EndRecurrenceRequest(Boolean cancelPending) {

    boolean cancelsPending() {
        return Boolean.TRUE.equals(cancelPending);
    }
}
