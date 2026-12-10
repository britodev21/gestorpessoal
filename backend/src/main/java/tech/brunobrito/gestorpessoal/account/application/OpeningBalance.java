package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Saldo inicial de uma conta: a movimentação, o valor (pode ser zero ou negativo) e a data (RN-03). */
public record OpeningBalance(UUID transactionId, BigDecimal amount, LocalDate date) {
}
