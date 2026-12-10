package tech.brunobrito.gestorpessoal.card.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.card.application.CreditCardResponse;
import tech.brunobrito.gestorpessoal.card.application.CreditCardService;
import tech.brunobrito.gestorpessoal.card.application.InvoiceResponse;

/**
 * Cartões de crédito do tenant ativo e as faturas deles (docs/architecture.md §10.6). Exige o header X-Tenant-Id.
 * Arquivar e reativar são os da conta do cartão.
 */
@RestController
@RequestMapping(CreditCardController.BASE_PATH)
public class CreditCardController {

    static final String BASE_PATH = "/api/v1/credit-cards";

    private final CreditCardService service;

    public CreditCardController(CreditCardService service) {
        this.service = service;
    }

    @GetMapping
    List<CreditCardResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    CreditCardResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    ResponseEntity<CreditCardResponse> create(@Valid @RequestBody CreditCardRequest request) {
        CreditCardResponse card = service.create(request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + card.id())).body(card);
    }

    @PutMapping("/{id}")
    CreditCardResponse update(@PathVariable UUID id, @Valid @RequestBody CreditCardRequest request) {
        return service.update(id, request.toCommand());
    }

    @GetMapping("/{id}/invoices/{month}")
    InvoiceResponse invoice(@PathVariable UUID id, @PathVariable String month) {
        return service.invoice(id, month);
    }
}
