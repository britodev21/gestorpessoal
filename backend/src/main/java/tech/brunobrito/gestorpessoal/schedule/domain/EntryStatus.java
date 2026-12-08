package tech.brunobrito.gestorpessoal.schedule.domain;

/**
 * Situação gravada do lançamento previsto (RN-11). "Atrasado" não é gravado: é calculado na leitura
 * (RN-12).
 */
public enum EntryStatus {
    PENDING,
    PARTIALLY_PAID,
    PAID,
    CANCELED
}
