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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceResponse;
import tech.brunobrito.gestorpessoal.schedule.application.RecurrenceService;

/** Recorrências: regras que geram os lançamentos previstos (docs/architecture.md §10.5). */
@RestController
@RequestMapping(RecurrenceController.BASE_PATH)
public class RecurrenceController {

    static final String BASE_PATH = "/api/v1/recurrences";

    private final RecurrenceService recurrenceService;

    public RecurrenceController(RecurrenceService recurrenceService) {
        this.recurrenceService = recurrenceService;
    }

    @GetMapping
    List<RecurrenceResponse> list() {
        return recurrenceService.list();
    }

    @GetMapping("/{id}")
    RecurrenceResponse get(@PathVariable UUID id) {
        return recurrenceService.get(id);
    }

    @PostMapping
    ResponseEntity<RecurrenceResponse> create(@AuthenticationPrincipal Jwt jwt,
                                              @Valid @RequestBody RecurrenceRequest request) {
        RecurrenceResponse rule = recurrenceService.create(UUID.fromString(jwt.getSubject()), request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + rule.id())).body(rule);
    }

    @PutMapping("/{id}")
    RecurrenceResponse update(@PathVariable UUID id, @Valid @RequestBody RecurrenceRequest request) {
        return recurrenceService.update(id, request.toCommand(), Boolean.TRUE.equals(request.applyToPending()),
                Boolean.TRUE.equals(request.cancelPendingAfterEnd()));
    }

    @PostMapping("/{id}/end")
    RecurrenceResponse end(@PathVariable UUID id, @RequestBody(required = false) EndRecurrenceRequest request) {
        return recurrenceService.end(id, request != null && request.cancelsPending());
    }
}
