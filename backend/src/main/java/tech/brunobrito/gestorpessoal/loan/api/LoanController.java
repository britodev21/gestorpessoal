package tech.brunobrito.gestorpessoal.loan.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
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
import tech.brunobrito.gestorpessoal.loan.application.LoanCommand;
import tech.brunobrito.gestorpessoal.loan.application.LoanResponse;
import tech.brunobrito.gestorpessoal.loan.application.LoanService;

/** Empréstimos e financiamentos (docs/architecture.md §10.13). */
@RestController
@RequestMapping(LoanController.BASE_PATH)
public class LoanController {

    static final String BASE_PATH = "/api/v1/loans";

    private final LoanService service;

    public LoanController(LoanService service) {
        this.service = service;
    }

    /** O contrato como chega do formulário; as regras ficam no serviço, para o 400 trazer todos os erros juntos. */
    record LoanRequest(String name, String lender, BigDecimal principal, String system, BigDecimal interestRate,
                       BigDecimal installmentAmount, Integer installmentCount, LocalDate startDate,
                       LocalDate firstDueDate, UUID categoryId, UUID accountId,
                       @Size(max = 1000, message = "Use no máximo 1000 caracteres.") String notes) {

        LoanCommand toCommand() {
            return new LoanCommand(name, lender, principal, system, interestRate, installmentAmount, installmentCount,
                    startDate, firstDueDate, categoryId, accountId, notes);
        }
    }

    record CancelRequest(@NotBlank(message = "Informe o motivo.")
                         @Size(max = 255, message = "Use no máximo 255 caracteres.") String reason) {
    }

    @GetMapping
    List<LoanResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    LoanResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    ResponseEntity<LoanResponse> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody LoanRequest request) {
        LoanResponse loan = service.create(UUID.fromString(jwt.getSubject()), request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + loan.id())).body(loan);
    }

    @PostMapping("/preview")
    LoanResponse.Preview preview(@Valid @RequestBody LoanRequest request) {
        return service.preview(request.toCommand());
    }

    @PostMapping("/{id}/cancel")
    LoanResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                        @Valid @RequestBody CancelRequest request) {
        return service.cancel(id, UUID.fromString(jwt.getSubject()), request.reason());
    }
}
