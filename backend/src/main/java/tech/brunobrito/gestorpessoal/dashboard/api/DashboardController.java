package tech.brunobrito.gestorpessoal.dashboard.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.dashboard.application.AgendaResponse;
import tech.brunobrito.gestorpessoal.dashboard.application.DashboardResponse;
import tech.brunobrito.gestorpessoal.dashboard.application.DashboardService;
import tech.brunobrito.gestorpessoal.dashboard.application.SummaryResponse;
import tech.brunobrito.gestorpessoal.dashboard.application.SummaryService;

/** Visão geral, agenda e Resumo do tenant ativo (docs/architecture.md §10.7 e §10.21). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping("/api/v1")
public class DashboardController {

    private final DashboardService service;
    private final SummaryService summaries;

    public DashboardController(DashboardService service, SummaryService summaries) {
        this.service = service;
        this.summaries = summaries;
    }

    @GetMapping("/dashboard")
    DashboardResponse dashboard() {
        return service.dashboard();
    }

    /** A agenda de um mês ("aaaa-mm"); sem {@code month}, o mês atual. */
    @GetMapping("/agenda")
    AgendaResponse agenda(@RequestParam(required = false) String month) {
        return service.agenda(month);
    }

    /**
     * O Resumo do período ({@code DAY}, {@code WEEK} ou {@code MONTH}; sem nada, o mês) que contém {@code date}
     * ("aaaa-mm-dd"; sem nada, hoje).
     */
    @GetMapping("/summary")
    SummaryResponse summary(@RequestParam(required = false) String period,
                            @RequestParam(required = false) String date) {
        return summaries.summary(period, date);
    }
}
