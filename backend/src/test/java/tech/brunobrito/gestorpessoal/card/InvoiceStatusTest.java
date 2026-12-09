package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceStatus;

/** Situação da fatura, calculada com o "hoje" do espaço (RN-99, §12 item 81). */
class InvoiceStatusTest {

    private static final LocalDate CLOSING = LocalDate.of(2027, 3, 3);
    private static final LocalDate DUE = LocalDate.of(2027, 3, 10);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private static InvoiceStatus on(String today, String remaining, String paid) {
        return InvoiceStatus.of(LocalDate.parse(today), CLOSING, DUE, new BigDecimal(remaining), new BigDecimal(paid));
    }

    @Test
    void openUntilClosing() {
        assertThat(on("2027-03-02", "100.00", "0.00")).isEqualTo(InvoiceStatus.OPEN);
        assertThat(on("2027-03-02", "0.00", "100.00")).isEqualTo(InvoiceStatus.OPEN);
    }

    @Test
    void closedOnClosingDay() {
        assertThat(on("2027-03-03", "100.00", "0.00")).isEqualTo(InvoiceStatus.CLOSED);
        assertThat(on("2027-03-10", "100.00", "0.00")).isEqualTo(InvoiceStatus.CLOSED);
    }

    @Test
    void partiallyPaidBeforeDue() {
        assertThat(on("2027-03-05", "60.00", "40.00")).isEqualTo(InvoiceStatus.PARTIALLY_PAID);
    }

    @Test
    void paidWhenNothingRemains() {
        assertThat(on("2027-03-20", "0.00", "100.00")).isEqualTo(InvoiceStatus.PAID);
    }

    @Test
    void paidWhenZeroAfterClosing() {
        assertThat(InvoiceStatus.of(LocalDate.of(2027, 3, 4), CLOSING, DUE, ZERO, ZERO)).isEqualTo(InvoiceStatus.PAID);
    }

    @Test
    void overdueAfterDueWithRemaining() {
        assertThat(on("2027-03-11", "100.00", "0.00")).isEqualTo(InvoiceStatus.OVERDUE);
    }

    @Test
    void overdueWinsOverPartial() {
        assertThat(on("2027-03-11", "60.00", "40.00")).isEqualTo(InvoiceStatus.OVERDUE);
    }
}
