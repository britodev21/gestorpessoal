package tech.brunobrito.gestorpessoal.account.application;

import tech.brunobrito.gestorpessoal.account.domain.AccountType;

/** Dados de criação ou edição de uma conta. O saldo inicial é uma movimentação à parte (RN-03). */
public record AccountCommand(String name, AccountType type) {
}
