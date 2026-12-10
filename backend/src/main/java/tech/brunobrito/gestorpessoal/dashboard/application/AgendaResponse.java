package tech.brunobrito.gestorpessoal.dashboard.application;

import java.time.LocalDate;
import java.util.List;
import tech.brunobrito.gestorpessoal.schedule.application.EntryResponse;

/**
 * A agenda de um mês (docs/architecture.md §10.7, RN-41): os lançamentos que vencem nele, sem os cancelados, e o
 * saldo previsto no fim de cada dia de hoje em diante dentro do mês (RN-42).
 */
public record AgendaResponse(String month, LocalDate today, List<EntryResponse> entries, List<Day> projection) {

    public record Day(LocalDate date, String balance) {
    }
}
