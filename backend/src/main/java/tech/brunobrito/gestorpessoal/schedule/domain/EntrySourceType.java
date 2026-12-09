package tech.brunobrito.gestorpessoal.schedule.domain;

/** Origem do lançamento previsto: manual, recorrência, parcela (fase 4) ou fatura de cartão (fase 5). */
public enum EntrySourceType {
    MANUAL,
    RECURRENCE,
    INSTALLMENT,
    INVOICE
}
