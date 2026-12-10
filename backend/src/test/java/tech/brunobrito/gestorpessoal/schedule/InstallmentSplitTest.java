package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentSplit;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentSplit.Part;

/** Divisão das parcelas (RN-31 a RN-33): os centavos vão para a 1ª, e os vencimentos são mensais. */
class InstallmentSplitTest {

    private static final LocalDate JAN_31 = LocalDate.parse("2027-01-31");

    @Test
    void centsGoToTheFirst() {
        InstallmentSplit split = InstallmentSplit.fromTotal(new BigDecimal("1000.00"), 3, JAN_31);

        assertThat(split.total()).isEqualByComparingTo("1000.00");
        assertThat(split.parts()).containsExactly(
                new Part(1, new BigDecimal("333.34"), JAN_31),
                new Part(2, new BigDecimal("333.33"), LocalDate.parse("2027-02-28")),
                new Part(3, new BigDecimal("333.33"), LocalDate.parse("2027-03-31")));
    }

    @Test
    void fromInstallmentMultiplies() {
        InstallmentSplit split = InstallmentSplit.fromInstallment(new BigDecimal("150"), 4, JAN_31);

        assertThat(split.total()).isEqualTo(new BigDecimal("600.00"));
        assertThat(split.parts()).extracting(Part::amount).containsOnly(new BigDecimal("150.00"));
        assertThat(split.parts()).extracting(Part::number).containsExactly(1, 2, 3, 4);
    }

    @Test
    void singleInstallmentIsTheTotal() {
        InstallmentSplit split = InstallmentSplit.fromTotal(new BigDecimal("99.99"), 1, JAN_31);

        assertThat(split.parts()).containsExactly(new Part(1, new BigDecimal("99.99"), JAN_31));
    }

    @Test
    void tooSmallIsRejected() {
        assertThatThrownBy(() -> InstallmentSplit.fromTotal(new BigDecimal("0.02"), 3, JAN_31))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(InstallmentSplit.fromTotal(new BigDecimal("0.03"), 3, JAN_31).parts())
                .extracting(Part::amount).containsOnly(new BigDecimal("0.01"));
    }
}
