package tech.brunobrito.gestorpessoal.dashboard.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.dashboard.application.DashboardResponse;
import tech.brunobrito.gestorpessoal.dashboard.application.DashboardService;

/** Visão geral e agenda do tenant ativo (docs/architecture.md §10.7). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping("/api/v1")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/dashboard")
    DashboardResponse dashboard() {
        return service.dashboard();
    }
}
