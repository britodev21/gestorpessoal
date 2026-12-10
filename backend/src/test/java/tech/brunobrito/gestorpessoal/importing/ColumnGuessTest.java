package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnGuess;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnMapping;

/** Sugestão do mapeamento pelos cabeçalhos ou, sem cabeçalho, pelo conteúdo (docs/architecture.md §10.9). */
class ColumnGuessTest {

    @Test
    void nubankAccountStatement() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Valor", "Identificador", "Descrição"),
                List.of("08/12/2026", "-25.90", "6750c2a1-9a1b", "Compra no débito - Padaria")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 3, 1, null, null));
    }

    @Test
    void bancoDoBrasilPrefersTheExactNameOverTipoLancamento() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Tipo Lançamento", "Lançamento", "Detalhes", "N° documento", "Valor"),
                List.of("08/12/2026", "Saída", "Pix enviado", "Maria", "123", "-50,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 2, 5, null, null));
    }

    @Test
    void itauWithCurrencyInTheHeader() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("data", "lançamento", "ag./origem", "valor (R$)", "saldos (R$)"),
                List.of("08/12/2026", "PIX TRANSF", "", "-50,00", "")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 1, 3, null, null));
    }

    @Test
    void separateDebitAndCreditColumns() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Histórico", "Débito", "Crédito", "Saldo"),
                List.of("08/12/2026", "Mercado", "312,45", "", "1.000,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 1, null, 2, 3));
    }

    @Test
    void withoutHeaderGuessesFromTheContent() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("08/12/2026", "123", "Mercado Bom Preço", "-312,45"),
                List.of("09/12/2026", "124", "Salário", "5.200,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(false, 0, 2, 3, null, null));
    }

    @Test
    void unknownNamesLeaveTheChoiceOpen() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(List.of("Coluna A", "Coluna B")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, null, null, null, null, null));
    }
}
