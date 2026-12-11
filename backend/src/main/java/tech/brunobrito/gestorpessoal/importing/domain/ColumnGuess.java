package tech.brunobrito.gestorpessoal.importing.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * Sugere o mapeamento de colunas (docs/architecture.md §10.9). Com cabeçalho, pelo nome sem acento e em minúsculas:
 * nome igual vale mais que começar com o nome, que vale mais que conter; no empate, a ordem das palavras e depois a
 * da coluna. Sem cabeçalho, ou para o que o nome não resolveu, pelo conteúdo da primeira linha de dados: a primeira
 * data, o último valor e o texto mais longo.
 *
 * <p>Na coluna única com sinal, também sugere como o arquivo mostra o gasto (decisão 164), olhando todas as linhas:
 * primeiro pelas descrições de dinheiro que entra ("estorno", "recebido", "salário"…), que no extrato da conta vêm
 * positivas e na fatura do cartão, negativas; sem essas pistas, a partir de 5 linhas, 80% ou mais positivas é fatura de
 * cartão (são as compras). No resto vale a regra do extrato da conta: o gasto vem negativo.
 */
public final class ColumnGuess {

    private static final List<String> DATE = List.of("data", "date", "dt");
    private static final List<String> DESCRIPTION =
            List.of("descricao", "historico", "lancamento", "detalhes", "memo", "estabelecimento");
    private static final List<String> AMOUNT = List.of("valor", "amount", "quantia", "value");
    private static final List<String> DEBIT = List.of("debito", "saida", "saidas");
    private static final List<String> CREDIT = List.of("credito", "entrada", "entradas");
    /** Descrições de dinheiro que entra: no extrato da conta vêm positivas; na fatura do cartão, negativas. */
    private static final List<String> MONEY_IN = List.of("estorno", "reembolso", "recebid", "recebimento", "salario",
            "rendimento", "devolucao", "cashback", "deposito");
    private static final int MIN_ROWS_BY_MAJORITY = 5;

    private ColumnGuess() {
    }

    public static ColumnMapping guess(List<List<String>> rows) {
        if (rows.isEmpty()) {
            return new ColumnMapping(true, null, null, null, null, null, false);
        }
        List<String> first = rows.getFirst();
        boolean hasHeader = first.stream().noneMatch(cell -> ValueParser.parseDate(cell).isPresent());
        Integer date = null;
        Integer description = null;
        Integer amount = null;
        Integer debit = null;
        Integer credit = null;
        if (hasHeader) {
            date = byName(first, DATE);
            description = byName(first, DESCRIPTION);
            amount = byName(first, AMOUNT);
            if (amount == null) {
                debit = byName(first, DEBIT);
                credit = byName(first, CREDIT);
            }
        }
        List<String> data = hasHeader ? (rows.size() > 1 ? rows.get(1) : List.of()) : first;
        if (date == null) {
            date = firstDate(data);
        }
        if (amount == null && debit == null && credit == null) {
            amount = lastAmount(data, date);
        }
        if (description == null) {
            description = longestText(data);
        }
        boolean positiveIsOut = amount != null
                && positiveIsOut(hasHeader ? rows.subList(1, rows.size()) : rows, description, amount);
        return new ColumnMapping(hasHeader, date, description, amount, debit, credit, positiveIsOut);
    }

    /** Se o gasto vem positivo (fatura de cartão): pelas descrições de dinheiro que entra e, sem elas, pela maioria. */
    private static boolean positiveIsOut(List<List<String>> data, Integer description, int amount) {
        int moneyInNegative = 0;
        int moneyInPositive = 0;
        int positive = 0;
        int negative = 0;
        for (List<String> row : data) {
            BigDecimal value = amount < row.size() ? ValueParser.parseAmount(row.get(amount)).orElse(null) : null;
            if (value == null || value.signum() == 0) {
                continue;
            }
            if (value.signum() > 0) {
                positive++;
            } else {
                negative++;
            }
            String text = description == null || description >= row.size() ? ""
                    : Fingerprints.normalize(row.get(description));
            if (MONEY_IN.stream().anyMatch(text::contains)) {
                if (value.signum() < 0) {
                    moneyInNegative++;
                } else {
                    moneyInPositive++;
                }
            }
        }
        if (moneyInNegative != moneyInPositive) {
            return moneyInNegative > moneyInPositive;
        }
        int total = positive + negative;
        return total >= MIN_ROWS_BY_MAJORITY && positive * 5 >= total * 4;
    }

    private static Integer byName(List<String> header, List<String> words) {
        Integer best = null;
        int bestScore = 0;
        int bestWord = Integer.MAX_VALUE;
        for (int column = 0; column < header.size(); column++) {
            String name = Fingerprints.normalize(header.get(column));
            for (int w = 0; w < words.size(); w++) {
                String word = words.get(w);
                int score = name.equals(word) ? 3 : name.startsWith(word) ? 2 : name.contains(word) ? 1 : 0;
                if (score > bestScore || (score == bestScore && score > 0 && w < bestWord)) {
                    best = column;
                    bestScore = score;
                    bestWord = w;
                }
            }
        }
        return best;
    }

    private static Integer firstDate(List<String> row) {
        for (int column = 0; column < row.size(); column++) {
            if (ValueParser.parseDate(row.get(column)).isPresent()) {
                return column;
            }
        }
        return null;
    }

    private static Integer lastAmount(List<String> row, Integer date) {
        for (int column = row.size() - 1; column >= 0; column--) {
            if (!Integer.valueOf(column).equals(date) && ValueParser.parseAmount(row.get(column)).isPresent()) {
                return column;
            }
        }
        return null;
    }

    private static Integer longestText(List<String> row) {
        Integer best = null;
        for (int column = 0; column < row.size(); column++) {
            String cell = row.get(column);
            boolean text = !cell.isBlank() && ValueParser.parseDate(cell).isEmpty()
                    && ValueParser.parseAmount(cell).isEmpty();
            if (text && (best == null || cell.length() > row.get(best).length())) {
                best = column;
            }
        }
        return best;
    }
}
