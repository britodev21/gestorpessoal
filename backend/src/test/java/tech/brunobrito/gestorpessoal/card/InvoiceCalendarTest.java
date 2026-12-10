package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceCalendar;

/** Datas da fatura (RN-92) e em qual fatura cai a compra (RN-93). */
class InvoiceCalendarTest {

    private static final YearMonth MARCH = YearMonth.of(2027, 3);
    private static final YearMonth FEBRUARY = YearMonth.of(2027, 2);

    private static Function<YearMonth, LocalDate> computed(int closingDay, int dueDay) {
        return month -> InvoiceCalendar.closingDate(month, closingDay, dueDay);
    }

    @Test
    void closesSameMonthWhenClosingBeforeDue() {
        assertThat(InvoiceCalendar.closingDate(MARCH, 3, 10)).isEqualTo(LocalDate.of(2027, 3, 3));
        assertThat(InvoiceCalendar.dueDate(MARCH, 10)).isEqualTo(LocalDate.of(2027, 3, 10));
    }

    @Test
    void closesPreviousMonthOtherwise() {
        assertThat(InvoiceCalendar.closingDate(MARCH, 28, 5)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(InvoiceCalendar.dueDate(MARCH, 5)).isEqualTo(LocalDate.of(2027, 3, 5));
        assertThat(InvoiceCalendar.closingDate(MARCH, 10, 10)).isEqualTo(LocalDate.of(2027, 2, 10));
    }

    @Test
    void missingDayIsLastDayOfMonth() {
        assertThat(InvoiceCalendar.closingDate(FEBRUARY, 31, 10)).isEqualTo(LocalDate.of(2027, 1, 31));
        assertThat(InvoiceCalendar.closingDate(MARCH, 31, 10)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(InvoiceCalendar.closingDate(FEBRUARY, 30, 31)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(InvoiceCalendar.dueDate(FEBRUARY, 31)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(InvoiceCalendar.dueDate(YearMonth.of(2028, 2), 30)).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void purchaseOnClosingDayGoesToNext() {
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 3, 3), computed(3, 10)))
                .isEqualTo(YearMonth.of(2027, 4));
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 3, 2), computed(3, 10))).isEqualTo(MARCH);
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 1, 15), computed(3, 10)))
                .isEqualTo(FEBRUARY);
    }

    @Test
    void lateClosingPurchase() {
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 2, 28), computed(28, 5)))
                .isEqualTo(YearMonth.of(2027, 4));
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 2, 27), computed(28, 5))).isEqualTo(MARCH);
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 12, 31), computed(31, 10)))
                .isEqualTo(YearMonth.of(2028, 2));
    }

    @Test
    void usesStoredClosingWhenGiven() {
        // fevereiro já existe e fecha em 03/02 (dias antigos); os dias atuais fechariam em 10/02
        Function<YearMonth, LocalDate> closingOf = month -> month.equals(FEBRUARY)
                ? LocalDate.of(2027, 2, 3)
                : InvoiceCalendar.closingDate(month, 10, 17);

        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 2, 5), closingOf)).isEqualTo(MARCH);
        assertThat(InvoiceCalendar.firstMonth(LocalDate.of(2027, 1, 25), closingOf)).isEqualTo(FEBRUARY);
    }
}
