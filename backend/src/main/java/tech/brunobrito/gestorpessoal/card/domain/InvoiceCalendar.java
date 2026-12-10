package tech.brunobrito.gestorpessoal.card.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.function.Function;

/** Datas da fatura (RN-92) e o mês em que cai uma compra (RN-93). Cálculo puro, sem banco. */
public final class InvoiceCalendar {

    /** A compra cai entre o mês dela e dois meses depois: o fechamento do mês M fica em M ou em M−1. */
    private static final int MONTHS_AHEAD = 2;

    private InvoiceCalendar() {
    }

    /** A fatura do mês vence no dia de vencimento dele; dia inexistente vira o último do mês. */
    public static LocalDate dueDate(YearMonth month, int dueDay) {
        return dayOf(month, dueDay);
    }

    /**
     * A fatura do mês fecha no dia de fechamento do mesmo mês, se ele vem antes do vencimento, ou no do mês
     * anterior; dia inexistente vira o último do mês.
     */
    public static LocalDate closingDate(YearMonth month, int closingDay, int dueDay) {
        return dayOf(closingDay < dueDay ? month : month.minusMonths(1), closingDay);
    }

    /**
     * O primeiro mês, do mês da compra até dois meses depois, cuja fatura fecha depois da compra: a compra no
     * dia do fechamento cai na fatura seguinte. {@code closingOf} dá o fechamento de cada mês: o gravado, se a
     * fatura já existe, ou o calculado com os dias atuais (decisão 80).
     */
    public static YearMonth firstMonth(LocalDate purchase, Function<YearMonth, LocalDate> closingOf) {
        YearMonth month = YearMonth.from(purchase);
        for (int i = 0; i < MONTHS_AHEAD; i++, month = month.plusMonths(1)) {
            if (closingOf.apply(month).isAfter(purchase)) {
                return month;
            }
        }
        return month;
    }

    private static LocalDate dayOf(YearMonth month, int day) {
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }
}
