package tech.brunobrito.gestorpessoal.account.application;

import java.util.UUID;

/** O que outros módulos precisam saber de uma conta para lançar nela: se existe no tenant e se está ativa. */
public record AccountSummary(UUID id, boolean active) {
}
