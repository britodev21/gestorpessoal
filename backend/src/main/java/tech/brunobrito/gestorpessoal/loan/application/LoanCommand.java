package tech.brunobrito.gestorpessoal.loan.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Dados do contrato (docs/architecture.md §10.13). {@code system} é "PRICE", "SAC" ou "FIXED"; a taxa é mensal em fração
 * (Price e SAC); o valor da parcela só na parcela informada; {@code startDate} nulo é hoje; a conta é opcional.
 */
public record LoanCommand(String name, String lender, BigDecimal principal, String system, BigDecimal interestRate,
                          BigDecimal installmentAmount, Integer installmentCount, LocalDate startDate,
                          LocalDate firstDueDate, UUID categoryId, UUID accountId, String notes) {
}
