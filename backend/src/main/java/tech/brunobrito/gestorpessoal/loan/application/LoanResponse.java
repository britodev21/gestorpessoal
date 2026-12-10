package tech.brunobrito.gestorpessoal.loan.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Contrato como a API devolve (docs/architecture.md §10.13): o saldo devedor (RN-104), a situação com quitado (RN-105),
 * o pago, a próxima parcela e, no detalhe, o cronograma. Valores em texto com 2 casas.
 */
public record LoanResponse(UUID id, String name, String lender, String principal, String system,
                           String interestRate, String installmentAmount, int installmentCount, LocalDate startDate,
                           LocalDate firstDueDate, UUID categoryId, UUID accountId, String notes, String status,
                           String balance, String totalAmount, String totalInterest, String paidAmount, int paidCount,
                           LocalDate nextDueDate, String nextAmount, String cancelReason,
                           List<Installment> installments) {

    /** Uma parcela: valor, amortização e juros (nulos na parcela informada), vencimento, lançamento e situação. */
    public record Installment(int number, LocalDate dueDate, String amount, String principal, String interest,
                              UUID entryId, String status) {
    }

    /** O cronograma sem gravar, para a prévia do formulário (decisão 128). */
    public record Preview(String totalAmount, String totalInterest, List<Installment> installments) {
    }

    static String money(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
