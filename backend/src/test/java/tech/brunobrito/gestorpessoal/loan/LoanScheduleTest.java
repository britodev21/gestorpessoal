package tech.brunobrito.gestorpessoal.loan;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.loan.domain.AmortizationSystem;
import tech.brunobrito.gestorpessoal.loan.domain.LoanSchedule;
import tech.brunobrito.gestorpessoal.loan.domain.LoanSchedule.Row;

/** Cronograma do empréstimo (RN-103): Price, SAC e parcela informada, com o arredondamento na última parcela. */
class LoanScheduleTest {

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static Row row(int number, String amount, String interest, String principal) {
        return new Row(number, money(amount), principal == null ? null : money(principal),
                interest == null ? null : money(interest));
    }

    private static BigDecimal sum(List<Row> rows, java.util.function.Function<Row, BigDecimal> field) {
        return rows.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void priceHasAFixedInstallmentAndTheLastOneTakesTheRounding() {
        List<Row> rows = LoanSchedule.of(AmortizationSystem.PRICE, money("10000.00"), money("0.0149"), 12, null);

        assertThat(rows).hasSize(12);
        assertThat(rows.getFirst()).isEqualTo(row(1, "916.23", "149.00", "767.23"));
        assertThat(rows.get(1)).isEqualTo(row(2, "916.23", "137.57", "778.66"));
        assertThat(rows.getLast()).isEqualTo(row(12, "916.20", "13.45", "902.75"));
        assertThat(sum(rows, Row::principal)).isEqualByComparingTo("10000.00");
        assertThat(sum(rows, Row::amount)).isEqualByComparingTo("10994.73");
    }

    @Test
    void priceWithoutInterestSplitsThePrincipal() {
        List<Row> rows = LoanSchedule.of(AmortizationSystem.PRICE, money("1000.00"), BigDecimal.ZERO, 3, null);

        assertThat(rows).containsExactly(row(1, "333.33", "0.00", "333.33"), row(2, "333.33", "0.00", "333.33"),
                row(3, "333.34", "0.00", "333.34"));
    }

    @Test
    void sacAmortizesTheSameEveryMonthWithDecreasingInterest() {
        List<Row> rows = LoanSchedule.of(AmortizationSystem.SAC, money("1000.00"), money("0.02"), 4, null);

        assertThat(rows).containsExactly(row(1, "270.00", "20.00", "250.00"), row(2, "265.00", "15.00", "250.00"),
                row(3, "260.00", "10.00", "250.00"), row(4, "255.00", "5.00", "250.00"));
    }

    @Test
    void sacPutsTheRoundingInTheLastAmortization() {
        List<Row> rows = LoanSchedule.of(AmortizationSystem.SAC, money("1000.00"), BigDecimal.ZERO, 3, null);

        assertThat(rows).extracting(Row::principal).containsExactly(money("333.33"), money("333.33"), money("333.34"));
    }

    @Test
    void aGivenInstallmentHasNoSplit() {
        List<Row> rows = LoanSchedule.of(AmortizationSystem.FIXED, money("1000.00"), null, 3, money("350.00"));

        assertThat(rows).containsExactly(row(1, "350.00", null, null), row(2, "350.00", null, null),
                row(3, "350.00", null, null));
    }
}
