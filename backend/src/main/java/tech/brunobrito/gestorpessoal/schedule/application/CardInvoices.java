package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * O que o módulo de lançamentos previstos precisa saber das faturas de cartão: de que cartão é cada uma, para o
 * link da tela e para a quitação ser uma transferência para a conta do cartão (RN-96). Declarada aqui e
 * implementada pelo módulo de cartões, para que lançamentos previstos não dependam dele.
 */
public interface CardInvoices {

    /** O cartão da fatura e a conta dele. */
    record CardInvoice(UUID creditCardId, UUID accountId) {
    }

    /** O cartão de cada fatura pedida; as que não existem no tenant ficam de fora. */
    Map<UUID, CardInvoice> cardsOf(Collection<UUID> invoiceIds);
}
