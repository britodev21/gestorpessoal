package tech.brunobrito.gestorpessoal.transaction.application;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * O que o módulo de movimentações precisa saber das quitações (RN-09, RN-15 a RN-17). Declarada aqui e
 * implementada pelo módulo de lançamentos previstos, para que movimentações não dependam dele.
 */
public interface Settlements {

    /** As alocações de cada movimentação pedida; quem não é quitação fica de fora do mapa. */
    Map<UUID, List<SettlementAllocation>> allocationsOf(Collection<UUID> transactionIds);

    /**
     * A movimentação acabou de ser cancelada (e gravada) na transação de quem chama: se era uma quitação,
     * recalcula a situação dos lançamentos que ela quitou (RN-16). Não faz nada se não era.
     */
    void settlementCanceled(UUID transactionId);

    /** As quitações com alguma alocação num lançamento da categoria (RN-17), mesmo canceladas. */
    Set<UUID> settlingCategory(UUID categoryId);

    /**
     * Quanto em dinheiro cada quitação pedida moveu nos lançamentos da categoria: Σ (valor + juros −
     * desconto) das alocações dela (RN-17). Quitação sem alocação na categoria fica de fora.
     */
    Map<UUID, BigDecimal> categoryCash(Collection<UUID> transactionIds, UUID categoryId);
}
