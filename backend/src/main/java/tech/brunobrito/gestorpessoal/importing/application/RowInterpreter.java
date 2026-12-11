package tech.brunobrito.gestorpessoal.importing.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.category.application.CategoryOption;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.importing.domain.ColumnMapping;
import tech.brunobrito.gestorpessoal.importing.domain.Fingerprints;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;
import tech.brunobrito.gestorpessoal.importing.domain.ValueParser;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService;
import tech.brunobrito.gestorpessoal.transaction.application.ImportedMovements;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Interpreta as linhas com o mapeamento (RN-52), marca as já importadas (RN-54) e as possíveis duplicatas (RN-55) e
 * sugere o tipo, a categoria e a quitação (RN-52a, decisões 104 e 105).
 */
@Component
class RowInterpreter {

    private static final int DESCRIPTION_MAX = 255;
    private static final int HISTORY = 2000;
    private static final int SETTLEMENT_WINDOW_DAYS = 7;
    private static final String OTHER_EXPENSES = "Outras despesas";
    private static final String OTHER_INCOME = "Outras receitas";
    private static final String INCOME = "INCOME";
    private static final String EXPENSE = "EXPENSE";

    private final ImportedMovements movements;
    private final CategoryService categories;
    private final ScheduleService schedule;
    private final JsonMapper json;

    RowInterpreter(ImportedMovements movements, CategoryService categories, ScheduleService schedule, JsonMapper json) {
        this.movements = movements;
        this.categories = categories;
        this.schedule = schedule;
        this.json = json;
    }

    private record Parsed(LocalDate date, String description, BigDecimal amount, ImportRow.Direction direction,
                          List<String> errors) {
    }

    List<String> cellsOf(ImportRow row) {
        return json.readValue(row.getRawData(), new TypeReference<List<String>>() { });
    }

    void interpret(UUID accountId, List<ImportRow> rows, ColumnMapping mapping, LocalDate today) {
        Map<String, Integer> occurrences = new HashMap<>();
        List<ImportRow> valid = new ArrayList<>();
        for (ImportRow row : rows) {
            Parsed parsed = parse(cellsOf(row), mapping, today);
            if (!parsed.errors().isEmpty()) {
                row.invalid(parsed.date(), parsed.description(), parsed.amount(), parsed.direction(),
                        json.writeValueAsString(parsed.errors()));
                continue;
            }
            String same = parsed.date() + "|" + parsed.amount() + "|" + parsed.direction() + "|"
                    + Fingerprints.normalize(parsed.description());
            int occurrence = occurrences.merge(same, 1, Integer::sum) - 1;
            row.interpreted(parsed.date(), parsed.description(), parsed.amount(), parsed.direction(),
                    Fingerprints.of(accountId, parsed.date(), parsed.amount(), parsed.direction(),
                            parsed.description(), occurrence));
            valid.add(row);
        }
        if (valid.isEmpty()) {
            return;
        }
        markDuplicates(accountId, valid);
        suggest(valid);
    }

    private void markDuplicates(UUID accountId, List<ImportRow> valid) {
        Set<String> known = movements.knownFingerprints(valid.stream().map(ImportRow::getFingerprint).toList());
        LocalDate from = valid.stream().map(ImportRow::getTransactionDate).min(LocalDate::compareTo).orElseThrow();
        LocalDate to = valid.stream().map(ImportRow::getTransactionDate).max(LocalDate::compareTo).orElseThrow();
        Set<String> posted = movements.postedKeys(accountId, from, to);
        for (ImportRow row : valid) {
            if (known.contains(row.getFingerprint())) {
                row.alreadyImported();
            } else if (posted.contains(ImportedMovements.key(row.getTransactionDate(), row.getAmount()))) {
                row.possibleDuplicate();
            }
        }
    }

    private void suggest(List<ImportRow> rows) {
        List<CategoryOption> active = categories.activeOptions();
        Map<UUID, String> activeTypes = new HashMap<>();
        active.forEach(category -> activeTypes.put(category.id(), category.type()));
        Map<String, UUID> history = new HashMap<>();
        for (ImportedMovements.Categorized movement : movements.recentCategorized(HISTORY)) {
            if (movement.type().equals(activeTypes.get(movement.categoryId()))) {
                history.putIfAbsent(movement.type() + "|" + Fingerprints.normalize(movement.description()),
                        movement.categoryId());
            }
        }
        UUID otherExpenses = byName(active, OTHER_EXPENSES, EXPENSE);
        UUID otherIncome = byName(active, OTHER_INCOME, INCOME);
        List<ScheduleService.OpenEntry> open = schedule.openEntries();
        Set<UUID> taken = new HashSet<>();
        for (ImportRow row : rows) {
            if (row.getStatus() == ImportRow.Status.DUPLICATE) {
                continue;
            }
            boolean in = row.getDirection() == ImportRow.Direction.IN;
            if (row.getStatus() == ImportRow.Status.VALID) {
                Optional<UUID> entry = singleCandidate(open, taken, row, in);
                if (entry.isPresent()) {
                    taken.add(entry.get());
                    row.classify(ImportRow.Type.SETTLEMENT, null, null, entry.get());
                    continue;
                }
            }
            String type = in ? INCOME : EXPENSE;
            UUID category = history.getOrDefault(type + "|" + Fingerprints.normalize(row.getDescription()),
                    in ? otherIncome : otherExpenses);
            row.classify(in ? ImportRow.Type.INCOME : ImportRow.Type.EXPENSE, category, null, null);
        }
    }

    /** O único lançamento aberto da mesma direção, com restante igual e vencimento a até 7 dias (decisão 104). */
    private static Optional<UUID> singleCandidate(List<ScheduleService.OpenEntry> open, Set<UUID> taken,
                                                  ImportRow row, boolean in) {
        List<UUID> candidates = open.stream()
                .filter(entry -> !taken.contains(entry.id()) && entry.receivable() == in
                        && entry.remaining().compareTo(row.getAmount()) == 0
                        && Math.abs(ChronoUnit.DAYS.between(entry.dueDate(), row.getTransactionDate()))
                        <= SETTLEMENT_WINDOW_DAYS)
                .map(ScheduleService.OpenEntry::id)
                .toList();
        return candidates.size() == 1 ? Optional.of(candidates.getFirst()) : Optional.empty();
    }

    private static UUID byName(List<CategoryOption> active, String name, String type) {
        return active.stream().filter(c -> c.type().equals(type) && c.name().equals(name)).map(CategoryOption::id)
                .findFirst().orElse(null);
    }

    private static Parsed parse(List<String> cells, ColumnMapping mapping, LocalDate today) {
        List<String> errors = new ArrayList<>();
        String dateText = cell(cells, mapping.dateColumn());
        LocalDate date = ValueParser.parseDate(dateText).orElse(null);
        if (date == null) {
            errors.add(dateText.isEmpty() ? "Data vazia." : "Data inválida: \"" + dateText + "\".");
        } else if (date.isAfter(today)) {
            errors.add("A data está no futuro.");
        }
        String description = cell(cells, mapping.descriptionColumn()).replaceAll("\\s+", " ");
        if (description.isEmpty()) {
            errors.add("Descrição vazia.");
        } else if (description.length() > DESCRIPTION_MAX) {
            description = description.substring(0, DESCRIPTION_MAX);
        }
        BigDecimal signed = null;
        if (mapping.splitAmount()) {
            BigDecimal debit = amountIn(cells, mapping.debitColumn(), "débito", errors);
            BigDecimal credit = amountIn(cells, mapping.creditColumn(), "crédito", errors);
            boolean hasDebit = debit != null && debit.signum() != 0;
            boolean hasCredit = credit != null && credit.signum() != 0;
            if (hasDebit && hasCredit) {
                errors.add("Débito e crédito preenchidos na mesma linha.");
            } else if (hasDebit) {
                signed = debit.abs().negate();
            } else if (hasCredit) {
                signed = credit.abs();
            } else if (errors.stream().noneMatch(e -> e.startsWith("Valor"))) {
                errors.add("Sem valor de débito nem de crédito.");
            }
        } else {
            String text = cell(cells, mapping.amountColumn());
            signed = ValueParser.parseAmount(text).orElse(null);
            if (signed == null) {
                errors.add(text.isEmpty() ? "Valor vazio." : "Valor inválido: \"" + text + "\".");
            } else if (signed.signum() == 0) {
                errors.add("O valor é zero.");
            } else if (mapping.positiveIsOut()) {
                // Fatura de cartão: o gasto vem positivo, e o estorno e o pagamento, negativos (decisão 164).
                signed = signed.negate();
            }
        }
        ImportRow.Direction direction = signed == null || signed.signum() == 0 ? null
                : signed.signum() < 0 ? ImportRow.Direction.OUT : ImportRow.Direction.IN;
        BigDecimal amount = direction == null ? null : signed.abs();
        return new Parsed(date, description.isEmpty() ? null : description, amount, direction, errors);
    }

    private static BigDecimal amountIn(List<String> cells, Integer column, String label, List<String> errors) {
        String text = cell(cells, column);
        if (text.isEmpty()) {
            return null;
        }
        Optional<BigDecimal> amount = ValueParser.parseAmount(text);
        if (amount.isEmpty()) {
            errors.add("Valor de " + label + " inválido: \"" + text + "\".");
        }
        return amount.orElse(null);
    }

    private static String cell(List<String> cells, Integer column) {
        return column == null || column >= cells.size() ? "" : cells.get(column).strip();
    }
}
