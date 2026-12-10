package tech.brunobrito.gestorpessoal.importing.domain;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Datas e valores do extrato (docs/architecture.md §10.9, RN-52).
 * <ul>
 *   <li>Datas: {@code dd/MM/aaaa}, {@code dd/MM/aa} (século 2000), {@code aaaa-MM-dd} (com ou sem hora),
 *       {@code dd-MM-aaaa} e {@code dd.MM.aaaa}.</li>
 *   <li>Valores: {@code R$}, sinal antes ou depois, parênteses como negativo. Com {@code .} e {@code ,} juntos, o
 *       último é o decimal. Com um só tipo de separador: repetido é de milhar; único, a vírgula é decimal e o ponto
 *       também, a não ser que venham exatamente 3 dígitos depois dele. No máximo 2 casas decimais.</li>
 * </ul>
 */
public final class ValueParser {

    private static final Pattern DAY_FIRST = Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2}|\\d{4})");
    private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})(?:[T ].*)?");
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final Pattern GROUPED = Pattern.compile("\\d{1,3}(?:[.,]\\d{3})+");

    private ValueParser() {
    }

    public static Optional<LocalDate> parseDate(String text) {
        String value = text == null ? "" : text.strip();
        try {
            Matcher iso = ISO.matcher(value);
            if (iso.matches()) {
                return Optional.of(LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
                        Integer.parseInt(iso.group(3))));
            }
            Matcher dayFirst = DAY_FIRST.matcher(value);
            if (dayFirst.matches()) {
                int year = Integer.parseInt(dayFirst.group(3));
                return Optional.of(LocalDate.of(year < 100 ? 2000 + year : year,
                        Integer.parseInt(dayFirst.group(2)), Integer.parseInt(dayFirst.group(1))));
            }
        } catch (DateTimeException invalid) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    public static Optional<BigDecimal> parseAmount(String text) {
        String value = text == null ? "" : text.replace(' ', ' ').replace(" ", "");
        boolean negative = false;
        if (value.startsWith("(") && value.endsWith(")")) {
            negative = true;
            value = value.substring(1, value.length() - 1);
        }
        value = value.replace("R$", "");
        if (value.startsWith("-") || value.startsWith("+")) {
            negative |= value.charAt(0) == '-';
            value = value.substring(1);
        } else if (value.endsWith("-")) {
            negative = true;
            value = value.substring(0, value.length() - 1);
        }
        boolean minus = negative;
        return plainNumber(value).map(number -> minus ? number.negate() : number);
    }

    /** O número sem sinal, já com o ponto como decimal; vazio quando não é um valor. */
    private static Optional<BigDecimal> plainNumber(String value) {
        if (value.isEmpty() || !value.chars().allMatch(c -> Character.isDigit(c) || c == '.' || c == ',')) {
            return Optional.empty();
        }
        int lastDot = value.lastIndexOf('.');
        int lastComma = value.lastIndexOf(',');
        String integer;
        String decimals;
        if (lastDot >= 0 && lastComma >= 0) {
            int decimal = Math.max(lastDot, lastComma);
            char thousands = decimal == lastDot ? ',' : '.';
            integer = value.substring(0, decimal);
            decimals = value.substring(decimal + 1);
            if (integer.indexOf(value.charAt(decimal)) >= 0 || !grouped(integer, thousands)) {
                return Optional.empty();
            }
        } else if (lastDot >= 0 || lastComma >= 0) {
            char separator = lastDot >= 0 ? '.' : ',';
            int count = (int) value.chars().filter(c -> c == separator).count();
            int after = value.length() - value.lastIndexOf(separator) - 1;
            if (count > 1 || (separator == '.' && after == 3)) {
                if (!grouped(value, separator)) {
                    return Optional.empty();
                }
                integer = value;
                decimals = "";
            } else {
                integer = value.substring(0, value.indexOf(separator));
                decimals = value.substring(value.indexOf(separator) + 1);
            }
        } else {
            integer = value;
            decimals = "";
        }
        String digits = integer.replace(".", "").replace(",", "");
        if (!DIGITS.matcher(digits).matches() || decimals.length() > 2
                || (!decimals.isEmpty() && !DIGITS.matcher(decimals).matches())) {
            return Optional.empty();
        }
        return Optional.of(new BigDecimal(digits + "." + (decimals + "00").substring(0, 2)));
    }

    /** Parte inteira com separador de milhar: só ele, em grupos de 3 depois do primeiro. */
    private static boolean grouped(String integer, char thousands) {
        if (integer.indexOf(thousands) < 0) {
            return DIGITS.matcher(integer).matches();
        }
        char other = thousands == '.' ? ',' : '.';
        return integer.indexOf(other) < 0 && GROUPED.matcher(integer).matches();
    }
}
