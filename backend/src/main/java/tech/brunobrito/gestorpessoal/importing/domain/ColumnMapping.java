package tech.brunobrito.gestorpessoal.importing.domain;

/**
 * Quais colunas (a partir de 0) têm a data, a descrição e o valor: uma coluna com sinal ({@code amountColumn}) ou
 * débito e crédito separados. {@code hasHeader} diz se a primeira linha é o cabeçalho.
 *
 * <p>{@code positiveIsOut} vale só para a coluna com sinal e diz como o arquivo mostra o gasto (decisão 164): falso é o
 * extrato da conta (o gasto vem negativo); verdadeiro é a fatura do cartão (o gasto vem positivo, e o estorno e o
 * pagamento, negativos). Com débito e crédito separados, a coluna dá a direção e ele fica falso.
 */
public record ColumnMapping(boolean hasHeader, Integer dateColumn, Integer descriptionColumn, Integer amountColumn,
                            Integer debitColumn, Integer creditColumn, boolean positiveIsOut) {

    public boolean splitAmount() {
        return amountColumn == null && (debitColumn != null || creditColumn != null);
    }
}
