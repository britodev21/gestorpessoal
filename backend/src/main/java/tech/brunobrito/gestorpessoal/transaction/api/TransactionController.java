package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.Valid;
import java.net.URI;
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
import tech.brunobrito.gestorpessoal.transaction.application.TransactionResponse;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;

/** Movimentações do tenant ativo (docs/architecture.md §10.3). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping(TransactionController.BASE_PATH)
public class TransactionController {

    static final String BASE_PATH = "/api/v1/transactions";

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping("/{id}")
    TransactionResponse get(@PathVariable UUID id) {
        return transactionService.getTransaction(id);
    }

    @PostMapping
    ResponseEntity<TransactionResponse> create(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody TransactionRequest request) {
        TransactionResponse transaction = transactionService.createTransaction(userId(jwt), request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + transaction.id())).body(transaction);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
