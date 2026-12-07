package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Efeito das movimentações no saldo das contas (RN-03). Declarada aqui e implementada pelo módulo de
 * movimentações, para que o módulo de contas não dependa dele.
 */
public interface AccountMovements {

    /**
     * Para cada conta pedida, a soma dos efeitos das movimentações não canceladas com data igual ou
     * posterior à data informada: receita soma, despesa subtrai, transferência subtrai da origem e soma no
     * destino. Conta sem movimentações dá zero.
     */
    Map<UUID, BigDecimal> netEffects(Map<UUID, LocalDate> sinceByAccount);
}
