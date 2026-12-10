package tech.brunobrito.gestorpessoal.importing.application;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.account.application.AccountService;
import tech.brunobrito.gestorpessoal.account.application.AccountSummary;
import tech.brunobrito.gestorpessoal.category.application.CategoryOption;
import tech.brunobrito.gestorpessoal.category.application.CategoryService;
import tech.brunobrito.gestorpessoal.importing.domain.Fingerprints;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService;
import tech.brunobrito.gestorpessoal.schedule.application.SettlementCommand;
import tech.brunobrito.gestorpessoal.schedule.application.SettlementService;
import tech.brunobrito.gestorpessoal.transaction.application.ImportedMovements;

/**
 * Os ajustes da revisão (RN-56) e a confirmação de cada linha (RN-52a, RN-57). As escolhas são conferidas contra o
 * estado atual: categoria ativa do tipo certo, a outra conta ativa e que não é cartão nem a do extrato (decisão 107),
 * lançamento previsto em aberto e da mesma direção.
 */
@Component
class ImportReview {

    private static final String CARD_TRANSFER =
            "Transferência para cartão não entra aqui. Para pagar a fatura, escolha Quitação.";

    private final CategoryService categories;
    private final AccountService accounts;
    private final ScheduleService schedule;
    private final SettlementService settlements;
    private final ImportedMovements movements;

    ImportReview(CategoryService categories, AccountService accounts, ScheduleService schedule,
                 SettlementService settlements, ImportedMovements movements) {
        this.categories = categories;
        this.accounts = accounts;
        this.schedule = schedule;
        this.settlements = settlements;
        this.movements = movements;
    }

    /** Aplica o ajuste na linha (e nas parecidas, se pedido) ou recusa com os erros por campo. */
    void update(UUID statementAccountId, ImportRow row, List<ImportRow> all, ImportRowCommand command) {
        Map<String, String> errors = new LinkedHashMap<>();
        ImportRow.Type type = command.rowType() == null ? row.getRowType() : typeOf(command.rowType(), errors);
        if (command.rowType() != null && type != null) {
            checkChoice(statementAccountId, row.getDirection(), type, command, errors);
        }
        String description = null;
        if (command.description() != null) {
            description = command.description().strip().replaceAll("\\s+", " ");
            if (description.isEmpty()) {
                errors.put("description", "Descreva a movimentação.");
            } else if (description.length() > 255) {
                errors.put("description", "Use até 255 caracteres.");
            }
        }
        if (!errors.isEmpty()) {
            throw ImportException.invalid(errors);
        }
        String similar = Fingerprints.normalize(row.getDescription());
        if (command.rowType() != null) {
            row.classify(type, command.categoryId(), command.counterpartAccountId(), command.scheduledEntryId());
        }
        if (description != null) {
            row.rename(description);
        }
        if (command.ignored() != null) {
            row.ignore(command.ignored());
        }
        if (Boolean.TRUE.equals(command.applyToSimilar()) && command.rowType() != null
                && type != ImportRow.Type.SETTLEMENT) {
            for (ImportRow other : all) {
                if (other != row && other.getStatus() == ImportRow.Status.VALID
                        && other.getDirection() == row.getDirection()
                        && Fingerprints.normalize(other.getDescription()).equals(similar)) {
                    other.classify(type, command.categoryId(), command.counterpartAccountId(), null);
                }
            }
        }
    }

    private static ImportRow.Type typeOf(String text, Map<String, String> errors) {
        try {
            return ImportRow.Type.valueOf(text);
        } catch (IllegalArgumentException invalid) {
            errors.put("rowType", "Tipo inválido.");
            return null;
        }
    }

    private void checkChoice(UUID statementAccountId, ImportRow.Direction direction, ImportRow.Type type,
                             ImportRowCommand command, Map<String, String> errors) {
        boolean in = direction == ImportRow.Direction.IN;
        switch (type) {
            case INCOME, EXPENSE -> {
                if (type == ImportRow.Type.INCOME && !in) {
                    errors.put("rowType", "Uma saída não pode ser receita.");
                } else if (type == ImportRow.Type.EXPENSE && in) {
                    errors.put("rowType", "Uma entrada não pode ser despesa.");
                } else if (command.categoryId() != null && !categoryFits(command.categoryId(), type)) {
                    errors.put("categoryId", in ? "Escolha uma categoria de receita ativa."
                            : "Escolha uma categoria de despesa ativa.");
                }
            }
            case TRANSFER -> {
                if (command.counterpartAccountId() != null) {
                    String problem = counterpartProblem(statementAccountId, command.counterpartAccountId());
                    if (problem != null) {
                        errors.put("counterpartAccountId", problem);
                    }
                }
            }
            case SETTLEMENT -> {
                if (command.scheduledEntryId() != null && !openEntryFits(command.scheduledEntryId(), in)) {
                    errors.put("scheduledEntryId", in ? "Escolha um lançamento a receber em aberto."
                            : "Escolha um lançamento a pagar em aberto.");
                }
            }
        }
    }

    private boolean categoryFits(UUID categoryId, ImportRow.Type type) {
        return categories.activeOptions().stream()
                .anyMatch(option -> option.id().equals(categoryId) && option.type().equals(type.name()));
    }

    private String counterpartProblem(UUID statementAccountId, UUID counterpartId) {
        if (counterpartId.equals(statementAccountId)) {
            return "Escolha uma conta diferente da do extrato.";
        }
        Optional<AccountSummary> account = accounts.lockForMovement(counterpartId);
        if (account.isEmpty()) {
            return "Conta não encontrada.";
        }
        if (account.get().creditCard()) {
            return CARD_TRANSFER;
        }
        return account.get().active() ? null : "A conta está arquivada.";
    }

    private boolean openEntryFits(UUID entryId, boolean in) {
        return schedule.openEntries().stream()
                .anyMatch(entry -> entry.id().equals(entryId) && entry.receivable() == in);
    }

    /**
     * Confere as linhas escolhidas contra o estado atual e devolve os problemas por linha ({@code rows[n]}). Também
     * calcula quanto de cada lançamento previsto cada quitação cobre, para duas linhas não quitarem o mesmo valor.
     */
    Map<String, String> problems(UUID statementAccountId, List<ImportRow> chosen, Map<UUID, BigDecimal> principals) {
        Map<UUID, CategoryOption> active = categories.activeOptions().stream()
                .collect(Collectors.toMap(CategoryOption::id, Function.identity()));
        Map<UUID, ScheduleService.OpenEntry> open = schedule.openEntries().stream()
                .collect(Collectors.toMap(ScheduleService.OpenEntry::id, Function.identity()));
        Map<UUID, BigDecimal> left = new HashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        // Outro extrato que se sobrepõe a este pode ter sido confirmado depois desta revisão (RN-54).
        Set<String> known = movements.knownFingerprints(chosen.stream().map(ImportRow::getFingerprint).toList());
        for (ImportRow row : chosen) {
            if (known.contains(row.getFingerprint())) {
                errors.put("rows[" + row.getRowNumber() + "]", "Outra importação já trouxe esta linha. Marque \"Ignorar\".");
                continue;
            }
            String problem = switch (row.getRowType()) {
                case INCOME, EXPENSE -> row.getCategoryId() == null ? "Escolha a categoria."
                        : active.containsKey(row.getCategoryId())
                        && active.get(row.getCategoryId()).type().equals(row.getRowType().name())
                        ? null : "A categoria foi arquivada. Escolha outra.";
                case TRANSFER -> row.getCounterpartAccountId() == null ? "Escolha a outra conta da transferência."
                        : counterpartProblem(statementAccountId, row.getCounterpartAccountId());
                case SETTLEMENT -> settlementProblem(row, open, left, principals);
            };
            if (problem != null) {
                errors.put("rows[" + row.getRowNumber() + "]", problem);
            }
        }
        return errors;
    }

    private static String settlementProblem(ImportRow row, Map<UUID, ScheduleService.OpenEntry> open,
                                            Map<UUID, BigDecimal> left, Map<UUID, BigDecimal> principals) {
        if (row.getScheduledEntryId() == null) {
            return "Escolha o lançamento previsto.";
        }
        ScheduleService.OpenEntry entry = open.get(row.getScheduledEntryId());
        if (entry == null) {
            return "O lançamento previsto já foi quitado ou cancelado.";
        }
        if (entry.receivable() != (row.getDirection() == ImportRow.Direction.IN)) {
            return "O lançamento previsto é de outra direção.";
        }
        BigDecimal remaining = left.getOrDefault(entry.id(), entry.remaining());
        if (remaining.signum() <= 0) {
            return "Outra linha já quita este lançamento.";
        }
        BigDecimal principal = row.getAmount().min(remaining);
        left.put(entry.id(), remaining.subtract(principal));
        principals.put(row.getId(), principal);
        return null;
    }

    /** Cria o que a linha pede (RN-52a) e devolve o id da movimentação. */
    UUID create(UUID userId, UUID statementAccountId, ImportRow row, BigDecimal principal) {
        boolean in = row.getDirection() == ImportRow.Direction.IN;
        return switch (row.getRowType()) {
            case INCOME, EXPENSE -> movements.createImported(userId, new ImportedMovements.ImportedMovement(
                    row.getRowType().name(), statementAccountId, null, row.getCategoryId(), row.getAmount(),
                    row.getTransactionDate(), row.getDescription(), row.getFingerprint()));
            case TRANSFER -> movements.createImported(userId, new ImportedMovements.ImportedMovement("TRANSFER",
                    in ? row.getCounterpartAccountId() : statementAccountId,
                    in ? statementAccountId : row.getCounterpartAccountId(), null, row.getAmount(),
                    row.getTransactionDate(), row.getDescription(), row.getFingerprint()));
            case SETTLEMENT -> {
                BigDecimal interest = row.getAmount().subtract(principal);
                UUID id = settlements.settle(userId, new SettlementCommand(statementAccountId, row.getTransactionDate(),
                        row.getDescription(), null, null, List.of(new SettlementCommand.Allocation(
                                row.getScheduledEntryId(), principal, interest.signum() == 0 ? null : interest,
                                null)))).id();
                movements.markImported(id, row.getFingerprint());
                yield id;
            }
        };
    }
}
