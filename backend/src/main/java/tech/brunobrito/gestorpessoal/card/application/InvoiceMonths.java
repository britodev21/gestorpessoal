package tech.brunobrito.gestorpessoal.card.application;

import java.time.YearMonth;
import java.util.List;

/** O mês da fatura em português, por extenso e em minúsculas: "março/2027" (§12 item 82). */
final class InvoiceMonths {

    private static final List<String> NAMES = List.of("janeiro", "fevereiro", "março", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro");

    private InvoiceMonths() {
    }

    static String label(YearMonth month) {
        return NAMES.get(month.getMonthValue() - 1) + "/" + month.getYear();
    }
}
