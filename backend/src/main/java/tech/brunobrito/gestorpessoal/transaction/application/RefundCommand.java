package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Estorno de uma compra no cartão (RN-110): valor, data (padrão: hoje) e descrição (padrão: "Estorno: …"). */
public record RefundCommand(BigDecimal amount, LocalDate date, String description) {
}
