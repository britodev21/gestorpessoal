package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentPlanResponse;
import tech.brunobrito.gestorpessoal.schedule.application.InstallmentService;

/** Parcelamentos de boleto e carnê (docs/architecture.md §10.5). */
@RestController
@RequestMapping(InstallmentPlanController.BASE_PATH)
public class InstallmentPlanController {

    static final String BASE_PATH = "/api/v1/installment-plans";

    private final InstallmentService installmentService;

    public InstallmentPlanController(InstallmentService installmentService) {
        this.installmentService = installmentService;
    }

    @GetMapping
    List<InstallmentPlanResponse> list() {
        return installmentService.list();
    }

    @GetMapping("/{id}")
    InstallmentPlanResponse get(@PathVariable UUID id) {
        return installmentService.get(id);
    }

    @PostMapping
    ResponseEntity<InstallmentPlanResponse> create(@AuthenticationPrincipal Jwt jwt,
                                                   @Valid @RequestBody InstallmentPlanRequest request) {
        InstallmentPlanResponse plan = installmentService.create(UUID.fromString(jwt.getSubject()),
                request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + plan.id())).body(plan);
    }

    @PostMapping("/{id}/cancel")
    InstallmentPlanResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelPlanRequest request) {
        return installmentService.cancel(id, request.reason());
    }
}
