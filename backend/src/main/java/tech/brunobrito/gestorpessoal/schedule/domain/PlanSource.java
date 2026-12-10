package tech.brunobrito.gestorpessoal.schedule.domain;

/** Origem do parcelamento: boleto ou carnê ({@code MANUAL}) ou compra parcelada no cartão (RN-95). */
public enum PlanSource {
    MANUAL,
    CREDIT_CARD,
    /** O cronograma de um empréstimo (RN-100). */
    LOAN
}
