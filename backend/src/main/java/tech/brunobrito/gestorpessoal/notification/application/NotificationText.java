package tech.brunobrito.gestorpessoal.notification.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Os textos dos avisos em português: reais, datas e meses (RN-131 a RN-134). */
final class NotificationText {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM");
    private static final List<String> MONTHS = List.of("janeiro", "fevereiro", "março", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro");

    private NotificationText() {
    }

    /** "R$ 1.020,00", com espaço comum depois do "R$". */
    static String brl(BigDecimal value) {
        NumberFormat format = NumberFormat.getCurrencyInstance(PT_BR);
        return format.format(value.setScale(2, RoundingMode.HALF_UP)).replace(' ', ' ');
    }

    static String date(LocalDate value) {
        return value.format(DATE);
    }

    static String shortDate(LocalDate value) {
        return value.format(SHORT);
    }

    static String month(YearMonth value) {
        return MONTHS.get(value.getMonthValue() - 1);
    }

    /** "em 3 dias", "amanhã" ou "hoje". */
    static String inDays(long days) {
        if (days == 0) return "hoje";
        if (days == 1) return "amanhã";
        return "em " + days + " dias";
    }
}
