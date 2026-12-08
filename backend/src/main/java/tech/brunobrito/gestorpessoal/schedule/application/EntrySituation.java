package tech.brunobrito.gestorpessoal.schedule.application;

/**
 * Filtro de situação da lista (docs/architecture.md §10.4). Em aberto inclui os atrasados; atrasado é
 * calculado com o "hoje" do fuso do espaço (RN-12).
 */
public enum EntrySituation {
    OPEN,
    OVERDUE,
    PAID,
    CANCELED
}
