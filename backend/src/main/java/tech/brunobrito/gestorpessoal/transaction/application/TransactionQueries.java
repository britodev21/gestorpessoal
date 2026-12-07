package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.application.AccountMovements;
import tech.brunobrito.gestorpessoal.category.application.CategoryUsage;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.AccountEffectsQuery;
import tech.brunobrito.gestorpessoal.transaction.infrastructure.FinancialTransactionRepository;

/**
 * O que os módulos de contas e categorias precisam saber das movimentações: o efeito no saldo (RN-03)
 * e se uma categoria está em uso (RN-02). Não depende dos serviços desses módulos, para não haver ciclo.
 */
@Service
public class TransactionQueries implements AccountMovements, CategoryUsage {

    private final AccountEffectsQuery effectsQuery;
    private final FinancialTransactionRepository repository;

    public TransactionQueries(AccountEffectsQuery effectsQuery, FinancialTransactionRepository repository) {
        this.effectsQuery = effectsQuery;
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> netEffects(Map<UUID, LocalDate> sinceByAccount) {
        return effectsQuery.netEffects(sinceByAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isUsed(UUID categoryId) {
        return repository.existsByCategoryId(categoryId);
    }
}
