package tech.brunobrito.gestorpessoal.card.domain;

/** Bandeira do cartão (docs/database.md §3.8). Nenhum número de cartão é guardado. */
public enum CardBrand {
    VISA,
    MASTERCARD,
    ELO,
    AMEX,
    HIPERCARD,
    OTHER
}
