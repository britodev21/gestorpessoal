package tech.brunobrito.gestorpessoal.account.application;

import java.util.UUID;

/**
 * O que outros módulos precisam saber de uma conta para lançar nela: se existe no tenant, se está ativa e se é a
 * conta de um cartão de crédito (RN-90).
 */
public record AccountSummary(UUID id, boolean active, boolean creditCard) {
}
