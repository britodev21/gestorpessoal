package tech.brunobrito.gestorpessoal.schedule.domain;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Datas de uma recorrência (RN-21). A ocorrência k é o início mais k × intervalo unidades, sempre contada a
 * partir do início: no mês sem o dia, vale o último dia do mês, e o mês seguinte volta ao dia original
 * (31/01 → 28/02 → 31/03). Nenhuma ocorrência depois do fim.
 */
public record RecurrenceSchedule(RecurrenceFrequency frequency, int intervalCount, LocalDate startDate,
                                 LocalDate endDate) {

    public LocalDate occurrence(int k) {
        return startDate.plus((long) k * intervalCount, frequency.unit());
    }

    /** A primeira ocorrência em {@code from} ou depois; vazia se passar do fim. */
    public Optional<LocalDate> firstOnOrAfter(LocalDate from) {
        int k = 0;
        if (from.isAfter(startDate)) {
            // As ocorrências crescem com k: começa um intervalo antes da estimativa e avança até alcançar.
            long units = frequency.unit().between(startDate, from);
            k = (int) Math.max(0, units / intervalCount - 1);
        }
        LocalDate candidate = occurrence(k);
        while (candidate.isBefore(from)) {
            k++;
            candidate = occurrence(k);
        }
        return endDate != null && candidate.isAfter(endDate) ? Optional.empty() : Optional.of(candidate);
    }

    /** A primeira ocorrência depois de {@code date}. */
    public Optional<LocalDate> after(LocalDate date) {
        return firstOnOrAfter(date.plusDays(1));
    }
}
