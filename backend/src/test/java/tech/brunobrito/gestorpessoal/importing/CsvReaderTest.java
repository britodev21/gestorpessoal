package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.importing.domain.CsvReader;
import tech.brunobrito.gestorpessoal.importing.domain.ImportFileException;

/** Leitura do CSV (RN-51, decisão 108): separador, aspas, codificação e linhas vazias. */
class CsvReaderTest {

    private static List<List<String>> read(String text) {
        return CsvReader.read(text.getBytes(StandardCharsets.UTF_8)).rows();
    }

    @Test
    void detectsSemicolonCommaAndTab() {
        assertThat(read("Data;Valor\n08/12/2026;-10,00\n")).containsExactly(
                List.of("Data", "Valor"), List.of("08/12/2026", "-10,00"));
        assertThat(read("Data,Valor\r\n2026-12-08,-10.00\r\n")).containsExactly(
                List.of("Data", "Valor"), List.of("2026-12-08", "-10.00"));
        assertThat(read("Data\tValor\n08/12/2026\t5\n")).containsExactly(
                List.of("Data", "Valor"), List.of("08/12/2026", "5"));
    }

    @Test
    void picksTheSeparatorThatAppearsMostInTheFirstLine() {
        assertThat(read("Data;Descrição;Valor\n08/12/2026;Café, pão;-10,50\n")).containsExactly(
                List.of("Data", "Descrição", "Valor"), List.of("08/12/2026", "Café, pão", "-10,50"));
    }

    @Test
    void handlesQuotesWithSeparatorsDoubledQuotesAndLineBreaks() {
        String csv = "\"Data\",\"Descrição\",\"Valor\"\n"
                + "\"08/12/2026\",\"Mercado \"\"Bom Preço\"\", loja 2\",\"-1.234,56\"\n"
                + "\"09/12/2026\",\"Linha\nquebrada\",\"5\"\n";

        assertThat(read(csv)).containsExactly(
                List.of("Data", "Descrição", "Valor"),
                List.of("08/12/2026", "Mercado \"Bom Preço\", loja 2", "-1.234,56"),
                List.of("09/12/2026", "Linha\nquebrada", "5"));
    }

    @Test
    void skipsBomBlankLinesAndTrimsCells() {
        byte[] bytes = ("﻿Data;Valor\n\n  08/12/2026 ; -10,00 \n;\n").getBytes(StandardCharsets.UTF_8);

        assertThat(CsvReader.read(bytes).rows()).containsExactly(
                List.of("Data", "Valor"), List.of("08/12/2026", "-10,00"));
    }

    @Test
    void readsIsoLatin1WhenTheFileIsNotUtf8() {
        byte[] bytes = "Data;Histórico;Valor\n08/12/2026;Ação Débito;-10,00\n".getBytes(StandardCharsets.ISO_8859_1);

        assertThat(CsvReader.read(bytes).rows()).containsExactly(
                List.of("Data", "Histórico", "Valor"), List.of("08/12/2026", "Ação Débito", "-10,00"));
    }

    @Test
    void singleColumnFileHasNoSeparator() {
        assertThat(read("Descrição\nCafé\n")).containsExactly(List.of("Descrição"), List.of("Café"));
    }

    @Test
    void refusesAnUnclosedQuote() {
        assertThatThrownBy(() -> read("Data;Valor\n\"08/12/2026;-10,00\n"))
                .isInstanceOf(ImportFileException.class)
                .hasMessage("O arquivo tem aspas sem fechar a partir da linha 2.");
    }

    @Test
    void emptyFileHasNoRows() {
        assertThat(read("")).isEmpty();
        assertThat(read("\n \n")).isEmpty();
    }
}
