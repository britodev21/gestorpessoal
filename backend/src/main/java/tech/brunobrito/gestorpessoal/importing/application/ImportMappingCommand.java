package tech.brunobrito.gestorpessoal.importing.application;

/**
 * As colunas escolhidas no passo 2 (docs/architecture.md §10.9); a partir de 0. {@code positiveIsOut} diz que, na
 * coluna única com sinal, o gasto vem positivo (fatura de cartão, decisão 164); sem ele, vem negativo.
 */
public record ImportMappingCommand(Boolean hasHeader, Integer dateColumn, Integer descriptionColumn,
                                   Integer amountColumn, Integer debitColumn, Integer creditColumn,
                                   Boolean positiveIsOut) {
}
