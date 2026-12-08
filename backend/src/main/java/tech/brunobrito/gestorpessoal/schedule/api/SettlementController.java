package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.schedule.application.SettlementService;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionResponse;

/** Registrar quitação (docs/architecture.md §10.4). Responde com a movimentação criada. */
@RestController
@RequestMapping("/api/v1/settlements")
public class SettlementController {

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @PostMapping
    ResponseEntity<TransactionResponse> settle(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody SettlementRequest request) {
        TransactionResponse transaction = settlementService.settle(UUID.fromString(jwt.getSubject()), request.toCommand());
        return ResponseEntity.created(URI.create("/api/v1/transactions/" + transaction.id())).body(transaction);
    }
}
