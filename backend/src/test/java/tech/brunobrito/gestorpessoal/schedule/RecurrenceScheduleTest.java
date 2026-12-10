package tech.brunobrito.gestorpessoal.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceFrequency;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceSchedule;

/** Datas das ocorrências (RN-21): sempre a partir do início, com o último dia do mês quando o dia não existe. */
class RecurrenceScheduleTest {

    private static LocalDate date(String value) {
        return LocalDate.parse(value);
    }

    private static RecurrenceSchedule schedule(RecurrenceFrequency frequency, int interval, String start, String end) {
        return new RecurrenceSchedule(frequency, interval, date(start), end == null ? null : date(end));
    }

    @Test
    void monthlyOn31ClampsAndReturns() {
        RecurrenceSchedule monthly = schedule(RecurrenceFrequency.MONTHLY, 1, "2027-01-31", null);

        assertThat(IntStream.range(0, 5).mapToObj(monthly::occurrence))
                .containsExactly(date("2027-01-31"), date("2027-02-28"), date("2027-03-31"), date("2027-04-30"),
                        date("2027-05-31"));
        assertThat(monthly.after(date("2027-02-28"))).contains(date("2027-03-31"));
        assertThat(monthly.firstOnOrAfter(date("2027-04-01"))).contains(date("2027-04-30"));
    }

    @Test
    void yearlyOnLeapDay() {
        RecurrenceSchedule yearly = schedule(RecurrenceFrequency.YEARLY, 1, "2028-02-29", null);

        assertThat(yearly.occurrence(1)).isEqualTo(date("2029-02-28"));
        assertThat(yearly.occurrence(4)).isEqualTo(date("2032-02-29"));
        assertThat(yearly.after(date("2029-02-28"))).contains(date("2030-02-28"));
    }

    @Test
    void weeklyEveryTwoWeeks() {
        RecurrenceSchedule weekly = schedule(RecurrenceFrequency.WEEKLY, 2, "2026-12-08", null);

        assertThat(weekly.after(date("2026-12-08"))).contains(date("2026-12-22"));
        assertThat(weekly.firstOnOrAfter(date("2026-12-23"))).contains(date("2027-01-05"));
    }

    @Test
    void dailyFirstOnOrAfterFarAhead() {
        RecurrenceSchedule daily = schedule(RecurrenceFrequency.DAILY, 1, "2020-01-01", null);

        assertThat(daily.firstOnOrAfter(date("2026-12-08"))).contains(date("2026-12-08"));
        assertThat(daily.firstOnOrAfter(date("2019-05-01"))).contains(date("2020-01-01"));
    }

    @Test
    void monthlyEveryTwoMonths() {
        RecurrenceSchedule bimonthly = schedule(RecurrenceFrequency.MONTHLY, 2, "2027-01-05", null);

        assertThat(bimonthly.after(date("2027-01-05"))).contains(date("2027-03-05"));
        assertThat(bimonthly.firstOnOrAfter(date("2027-03-06"))).contains(date("2027-05-05"));
    }

    @Test
    void endDateStopsTheSchedule() {
        RecurrenceSchedule monthly = schedule(RecurrenceFrequency.MONTHLY, 1, "2027-01-05", "2027-03-04");

        assertThat(monthly.after(date("2027-01-05"))).contains(date("2027-02-05"));
        assertThat(monthly.after(date("2027-02-05"))).isEmpty();
        assertThat(monthly.firstOnOrAfter(date("2027-06-01"))).isEmpty();
    }
}
