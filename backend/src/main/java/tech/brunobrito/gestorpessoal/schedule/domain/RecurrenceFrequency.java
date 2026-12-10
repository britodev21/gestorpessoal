package tech.brunobrito.gestorpessoal.schedule.domain;

import java.time.temporal.ChronoUnit;

/** Unidade da recorrência (RN-21); o intervalo multiplica a unidade (2 + MONTHLY = bimestral). */
public enum RecurrenceFrequency {
    DAILY(ChronoUnit.DAYS),
    WEEKLY(ChronoUnit.WEEKS),
    MONTHLY(ChronoUnit.MONTHS),
    YEARLY(ChronoUnit.YEARS);

    private final ChronoUnit unit;

    RecurrenceFrequency(ChronoUnit unit) {
        this.unit = unit;
    }

    public ChronoUnit unit() {
        return unit;
    }
}
