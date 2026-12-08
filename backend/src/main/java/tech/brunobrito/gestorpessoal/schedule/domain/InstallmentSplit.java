package tech.brunobrito.gestorpessoal.schedule.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Divisão de um parcelamento (RN-31 a RN-33): parcela base = total ÷ N truncado em centavos, com o resto na
 * 1ª parcela; vencimentos mensais a partir do primeiro, com a regra de fim de mês da RN-21.
 */
public record InstallmentSplit(BigDecimal total, List<Part> parts) {

    public record Part(int number, BigDecimal amount, LocalDate dueDate) {
    }

    /** O usuário informou o total. Parcela base abaixo de R$ 0,01 → {@link IllegalArgumentException}. */
    public static InstallmentSplit fromTotal(BigDecimal total, int count, LocalDate firstDueDate) {
        BigDecimal scaled = total.setScale(2, RoundingMode.HALF_UP);
        BigDecimal base = scaled.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        if (base.signum() <= 0) {
            throw new IllegalArgumentException("Parcela abaixo de R$ 0,01");
        }
        BigDecimal first = scaled.subtract(base.multiply(BigDecimal.valueOf(count - 1L)));
        return new InstallmentSplit(scaled, parts(first, base, count, firstDueDate));
    }

    /** O usuário informou o valor de cada parcela: total = parcela × N. */
    public static InstallmentSplit fromInstallment(BigDecimal installment, int count, LocalDate firstDueDate) {
        BigDecimal amount = installment.setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Parcela abaixo de R$ 0,01");
        }
        return new InstallmentSplit(amount.multiply(BigDecimal.valueOf(count)),
                parts(amount, amount, count, firstDueDate));
    }

    private static List<Part> parts(BigDecimal first, BigDecimal others, int count, LocalDate firstDueDate) {
        List<Part> parts = new ArrayList<>(count);
        for (int k = 1; k <= count; k++) {
            parts.add(new Part(k, k == 1 ? first : others, firstDueDate.plusMonths(k - 1L)));
        }
        return List.copyOf(parts);
    }
}
