package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;

/** Valor em reais para as mensagens: "R$ 1.234,56". */
final class Money {

    private Money() {
    }

    static String brl(BigDecimal value) {
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"));
        // O Java usa espaço não separável entre "R$" e o número; a mensagem usa o espaço comum.
        return format.format(value.setScale(2, RoundingMode.HALF_UP)).replace('\u00a0', ' ');
    }
}
