package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.FinancialTransactionRepository;

/**
 * O que a importação de extrato precisa das movimentações (RN-54, RN-55, RN-57): fingerprints já gravados, as
 * movimentações da conta por data e valor, as categorias usadas por descrição e a marca de importada.
 */
@Service
public class ImportedMovements {

    /** Uma receita ou despesa ({@code type} "INCOME" ou "EXPENSE") com categoria, para sugerir a categoria. */
    public record Categorized(String type, String description, UUID categoryId) {
    }

    /**
     * Uma receita, despesa ou transferência de uma linha do extrato ({@code type} "INCOME", "EXPENSE" ou
     * "TRANSFER"). Na transferência, {@code accountId} é a conta de saída e {@code destinationAccountId} a de entrada.
     */
    public record ImportedMovement(String type, UUID accountId, UUID destinationAccountId, UUID categoryId,
                                   BigDecimal amount, LocalDate date, String description, String fingerprint) {
    }

    private final FinancialTransactionRepository repository;
    private final TransactionService transactions;

    public ImportedMovements(FinancialTransactionRepository repository, TransactionService transactions) {
        this.repository = repository;
        this.transactions = transactions;
    }

    /**
     * Cria a movimentação de uma linha confirmada, pelas regras de sempre (RN-03 a RN-07), e grava o fingerprint,
     * tudo na transação da confirmação (RN-57). Devolve o id da movimentação.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createImported(UUID userId, ImportedMovement movement) {
        TransactionResponse created = transactions.createTransaction(userId, new TransactionCommand(
                TransactionType.valueOf(movement.type()), movement.accountId(), movement.destinationAccountId(),
                movement.categoryId(), movement.amount(), movement.date(), movement.description(), null, null, null));
        markImported(created.id(), movement.fingerprint());
        return created.id();
    }

    /** Dos fingerprints informados, os que já estão em movimentações do tenant (mesmo canceladas). */
    @Transactional(readOnly = true)
    public Set<String> knownFingerprints(Collection<String> fingerprints) {
        return fingerprints.isEmpty() ? Set.of() : repository.findImportFingerprints(fingerprints);
    }

    /**
     * Chaves {@code aaaa-MM-dd|valor} das movimentações não canceladas que mexem na conta no período: saindo dela ou
     * entrando nela, inclusive a transferência que veio de outra conta (RN-55).
     */
    @Transactional(readOnly = true)
    public Set<String> postedKeys(UUID accountId, LocalDate from, LocalDate to) {
        return repository.findPostedTouching(accountId, from, to).stream()
                .map(t -> key(t.getDate(), t.getAmount()))
                .collect(Collectors.toSet());
    }

    public static String key(LocalDate date, java.math.BigDecimal amount) {
        return date + "|" + amount.setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }

    /** As receitas e despesas com categoria mais recentes, até {@code limit}. */
    @Transactional(readOnly = true)
    public List<Categorized> recentCategorized(int limit) {
        return repository.findRecentCategorized(PageRequest.of(0, limit)).stream()
                .map(t -> new Categorized(t.getType().name(), t.getDescription(), t.getCategoryId()))
                .toList();
    }

    /** Grava o fingerprint na movimentação recém-criada pela confirmação, na mesma transação (RN-57). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markImported(UUID transactionId, String fingerprint) {
        repository.findById(transactionId)
                .orElseThrow(() -> new IllegalStateException("Movimentação recém-criada não encontrada."))
                .markImported(fingerprint);
        repository.flush();
    }
}
