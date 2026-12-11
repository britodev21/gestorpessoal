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

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 3, 1, null, null, false));
    }

    @Test
    void bancoDoBrasilPrefersTheExactNameOverTipoLancamento() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Tipo Lançamento", "Lançamento", "Detalhes", "N° documento", "Valor"),
                List.of("08/12/2026", "Saída", "Pix enviado", "Maria", "123", "-50,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 2, 5, null, null, false));
    }

    @Test
    void itauWithCurrencyInTheHeader() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("data", "lançamento", "ag./origem", "valor (R$)", "saldos (R$)"),
                List.of("08/12/2026", "PIX TRANSF", "", "-50,00", "")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 1, 3, null, null, false));
    }

    /** Fatura do cartão (como a do Nubank): a compra vem positiva, e o estorno e o pagamento, negativos. */
    @Test
    void cardStatementHasPositiveOutflows() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("date", "title", "amount"),
                List.of("2026-12-01", "Mercado Bom Preço", "312.45"),
                List.of("2026-12-02", "Estorno de Loja X", "-20.00"),
                List.of("2026-12-03", "Pagamento recebido", "-500.00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 1, 2, null, null, true));
    }

    /** Extrato da conta: o dinheiro que entra vem positivo, então vale a regra de sempre (negativo é saída). */
    @Test
    void accountStatementWithMoneyInKeepsNegativeOutflows() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Valor", "Identificador", "Descrição"),
                List.of("08/12/2026", "-25.90", "a1", "Compra no débito - Padaria"),
                List.of("09/12/2026", "1000.00", "a2", "Transferência recebida pelo Pix"),
                List.of("10/12/2026", "-40.00", "a3", "Pix enviado")));

        assertThat(mapping.positiveIsOut()).isFalse();
    }

    /** Sem pista na descrição, quase tudo positivo é fatura de cartão: são as compras. */
    @Test
    void mostlyPositiveAmountsWithoutHintsArePositiveOutflows() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Descrição", "Valor"),
                List.of("01/12/2026", "Mercado", "312,45"), List.of("02/12/2026", "Farmácia", "64,20"),
                List.of("03/12/2026", "Uber", "28,90"), List.of("04/12/2026", "Padaria", "12,00"),
                List.of("05/12/2026", "Ajuste", "-5,00")));

        assertThat(mapping.positiveIsOut()).isTrue();
    }

    /** Poucas linhas e nenhuma pista: fica a regra do extrato da conta. */
    @Test
    void fewRowsWithoutHintsKeepNegativeOutflows() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Descrição", "Valor"),
                List.of("01/12/2026", "Mercado", "312,45"), List.of("02/12/2026", "Farmácia", "64,20")));

        assertThat(mapping.positiveIsOut()).isFalse();
    }

    @Test
    void separateDebitAndCreditColumns() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("Data", "Histórico", "Débito", "Crédito", "Saldo"),
                List.of("08/12/2026", "Mercado", "312,45", "", "1.000,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, 0, 1, null, 2, 3, false));
    }

    @Test
    void withoutHeaderGuessesFromTheContent() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(
                List.of("08/12/2026", "123", "Mercado Bom Preço", "-312,45"),
                List.of("09/12/2026", "124", "Salário", "5.200,00")));

        assertThat(mapping).isEqualTo(new ColumnMapping(false, 0, 2, 3, null, null, false));
    }

    @Test
    void unknownNamesLeaveTheChoiceOpen() {
        ColumnMapping mapping = ColumnGuess.guess(List.of(List.of("Coluna A", "Coluna B")));

        assertThat(mapping).isEqualTo(new ColumnMapping(true, null, null, null, null, null, false));
    }
}
