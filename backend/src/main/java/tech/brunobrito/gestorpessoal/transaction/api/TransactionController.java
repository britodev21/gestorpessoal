package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionFilter;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionPage;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionResponse;
import tech.brunobrito.gestorpessoal.transaction.application.RefundCommand;
import tech.brunobrito.gestorpessoal.transaction.application.TransactionService;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/** Movimentações do tenant ativo (docs/architecture.md §10.3). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping(TransactionController.BASE_PATH)
public class TransactionController {

    static final String BASE_PATH = "/api/v1/transactions";

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping
    TransactionPage list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         @RequestParam(required = false) UUID accountId,
                         @RequestParam(required = false) UUID categoryId,
                         @RequestParam(required = false) TransactionType type,
                         @RequestParam(defaultValue = "false") boolean includeCanceled,
                         @RequestParam(defaultValue = "0") int page,
                         @RequestParam(defaultValue = "50") int size) {
        return transactionService.listTransactions(
                new TransactionFilter(from, to, accountId, categoryId, type, includeCanceled), page, size);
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

    @PutMapping("/{id}")
    TransactionResponse update(@PathVariable UUID id, @Valid @RequestBody TransactionRequest request) {
        return transactionService.updateTransaction(id, request.toCommand());
    }

    /** Estorno de uma compra no cartão (RN-110 a RN-112). */
    @PostMapping("/{id}/refunds")
    ResponseEntity<TransactionResponse> refund(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody RefundRequest request) {
        TransactionResponse refund = transactionService.refund(userId(jwt), id,
                new RefundCommand(request.amount(), request.date(), request.description()));
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + refund.id())).body(refund);
    }

    @PostMapping("/{id}/cancel")
    TransactionResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt,
                               @Valid @RequestBody CancelRequest request) {
        return transactionService.cancelTransaction(id, userId(jwt), request.reason());
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
