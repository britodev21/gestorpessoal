package tech.brunobrito.gestorpessoal.card.api;

import java.math.BigDecimal;

/** Levar o saldo para a fatura seguinte (RN-115): juros e IOF opcionais (RN-116). */
public record CarryOverRequest(BigDecimal interest, BigDecimal iof) {
}
