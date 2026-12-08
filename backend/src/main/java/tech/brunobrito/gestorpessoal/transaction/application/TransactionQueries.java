package tech.brunobrito.gestorpessoal.transaction.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountMovements;
import tech.brunobrito.gestorpessoal.account.application.AccountPosition;
import tech.brunobrito.gestorpessoal.account.application.OpeningBalance;
import tech.brunobrito.gestorpessoal.category.application.CategoryUsage;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.AccountPositionsQuery;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.FinancialTransactionRepository;

/**
 * O que os módulos de contas e categorias precisam saber das movimentações: o saldo e o saldo inicial (RN-03)
 * e se uma categoria está em uso (RN-02). Não depende dos serviços desses módulos, para não haver ciclo.
 */
@Service
public class TransactionQueries implements AccountMovements, CategoryUsage {

    private final AccountPositionsQuery positionsQuery;
    private final FinancialTransactionRepository repository;

    public TransactionQueries(AccountPositionsQuery positionsQuery, FinancialTransactionRepository repository) {
        this.positionsQuery = positionsQuery;
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AccountPosition> positions(Collection<UUID> accountIds) {
        Map<UUID, AccountPosition> positions = new HashMap<>();
        positionsQuery.positions(accountIds).forEach((id, p) -> positions.put(id, new AccountPosition(p.balance(),
                p.openingId() == null ? null : new OpeningBalance(p.openingId(), p.openingAmount(), p.openingDate()))));
        return positions;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isUsed(UUID categoryId) {
        return repository.existsByCategoryId(categoryId);
    }
}
