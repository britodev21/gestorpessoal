package tech.brunobrito.gestorpessoal.loan.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Cronograma do empréstimo (RN-103), com a taxa mensal em fração e arredondamento HALF_UP em 2 casas. Na Price e no
 * SAC, a última parcela amortiza o saldo que sobrou e absorve o arredondamento; na parcela informada, juros e
 * amortização ficam em branco.
 */
public final class LoanSchedule {

    private static final MathContext PRECISION = new MathContext(20, RoundingMode.HALF_UP);

    /** Uma parcela: número, valor, amortização e juros (nulos na parcela informada). */
    public record Row(int number, BigDecimal amount, BigDecimal principal, BigDecimal interest) {
    }

    private LoanSchedule() {
    }

    public static List<Row> of(AmortizationSystem system, BigDecimal principal, BigDecimal monthlyRate, int count,
                               BigDecimal installmentAmount) {
        return switch (system) {
            case PRICE -> price(principal, rate(monthlyRate), count);
            case SAC -> sac(principal, rate(monthlyRate), count);
            case FIXED -> fixed(money(installmentAmount), count);
        };
    }

    private static List<Row> price(BigDecimal principal, BigDecimal rate, int count) {
        BigDecimal installment = rate.signum() == 0
                ? money(principal.divide(BigDecimal.valueOf(count), PRECISION))
                : money(principal.multiply(rate).divide(BigDecimal.ONE.subtract(
                        BigDecimal.ONE.divide(BigDecimal.ONE.add(rate).pow(count), PRECISION)), PRECISION));
        List<Row> rows = new ArrayList<>();
        BigDecimal balance = money(principal);
        for (int number = 1; number <= count; number++) {
            BigDecimal interest = money(balance.multiply(rate));
            BigDecimal amortization = number == count ? balance : installment.subtract(interest);
            rows.add(new Row(number, amortization.add(interest), amortization, interest));
            balance = balance.subtract(amortization);
        }
        return rows;
    }

    private static List<Row> sac(BigDecimal principal, BigDecimal rate, int count) {
        BigDecimal amortization = money(principal.divide(BigDecimal.valueOf(count), PRECISION));
        List<Row> rows = new ArrayList<>();
        BigDecimal balance = money(principal);
        for (int number = 1; number <= count; number++) {
            BigDecimal interest = money(balance.multiply(rate));
            BigDecimal part = number == count ? balance : amortization;
            rows.add(new Row(number, part.add(interest), part, interest));
            balance = balance.subtract(part);
        }
        return rows;
    }

    private static List<Row> fixed(BigDecimal installment, int count) {
        List<Row> rows = new ArrayList<>();
        for (int number = 1; number <= count; number++) {
            rows.add(new Row(number, installment, null, null));
        }
        return rows;
    }

    private static BigDecimal rate(BigDecimal monthlyRate) {
        return monthlyRate == null ? BigDecimal.ZERO : monthlyRate;
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
