package tech.brunobrito.gestorpessoal.account.application;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * O que as movimentações dizem do saldo das contas (RN-03). Declarada aqui e implementada pelo módulo de
 * movimentações, para que o módulo de contas não dependa dele.
 */
public interface AccountMovements {

    /**
     * Para cada conta pedida, o saldo atual e o saldo inicial. O saldo é a soma dos efeitos das
     * movimentações não canceladas com data igual ou posterior à do saldo inicial não cancelado da conta
     * (sem ele, todas): saldo inicial soma o próprio valor, receita soma, despesa subtrai, transferência
     * subtrai da origem e soma no destino. Toda conta pedida aparece; sem movimentações, saldo zero.
     */
    Map<UUID, AccountPosition> positions(Collection<UUID> accountIds);
}
