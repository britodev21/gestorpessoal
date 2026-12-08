package tech.brunobrito.gestorpessoal.schedule.domain;

/** Origem do lançamento previsto: manual, recorrência ou parcela (fase 4). Fatura entra na fase 5. */
public enum EntrySourceType {
    MANUAL,
    RECURRENCE,
    INSTALLMENT
}
