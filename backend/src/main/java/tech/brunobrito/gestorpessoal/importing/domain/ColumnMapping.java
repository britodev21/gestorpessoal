package tech.brunobrito.gestorpessoal.importing.domain;

/**
 * Quais colunas (a partir de 0) têm a data, a descrição e o valor: uma coluna com sinal ({@code amountColumn}) ou
 * débito e crédito separados. {@code hasHeader} diz se a primeira linha é o cabeçalho.
 */
public record ColumnMapping(boolean hasHeader, Integer dateColumn, Integer descriptionColumn, Integer amountColumn,
                            Integer debitColumn, Integer creditColumn) {

    public boolean splitAmount() {
        return amountColumn == null && (debitColumn != null || creditColumn != null);
    }
}
