package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tech.brunobrito.gestorpessoal.importing.domain.ValueParser;

/** Datas e valores aceitos na importação (docs/architecture.md §10.9, RN-52). */
class ValueParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "08/12/2026|2026-12-08",
            "8/1/2026|2026-01-08",
            "08/12/26|2026-12-08",
            "2026-12-08|2026-12-08",
            "2026-12-08 10:15:00|2026-12-08",
            "2026-12-08T10:15:00|2026-12-08",
            "08-12-2026|2026-12-08",
            "08.12.2026|2026-12-08",
            "' 08/12/2026 '|2026-12-08",
    })
    void parsesDates(String text, String expected) {
        assertThat(ValueParser.parseDate(text)).contains(LocalDate.parse(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ontem", "31/02/2026", "2026/12/08", "12/2026", "08/13/2026", "1234"})
    void refusesWhatIsNotADate(String text) {
        assertThat(ValueParser.parseDate(text)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1.234,56|1234.56",
            "-1.234,56|-1234.56",
            "1234.56|1234.56",
            "-25.90|-25.90",
            "R$ 1.234,56|1234.56",
            "-R$ 10,00|-10.00",
            "R$ -10,00|-10.00",
            "(1.234,56)|-1234.56",
            "10,00-|-10.00",
            "+5,5|5.50",
            "1.234|1234.00",
            "12.345.678|12345678.00",
            "1,234.56|1234.56",
            "1234|1234.00",
            "0,00|0.00",
            "'  7,1 '|7.10",
    })
    void parsesAmounts(String text, String expected) {
        assertThat(ValueParser.parseAmount(text)).contains(new BigDecimal(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1,2,3", "1.2.3,4.5", "10,123", "12.3456", "--5", "R$"})
    void refusesWhatIsNotAnAmount(String text) {
        assertThat(ValueParser.parseAmount(text)).isEqualTo(Optional.empty());
    }
}
