package tech.brunobrito.gestorpessoal.schedule.api;

import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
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
import tech.brunobrito.gestorpessoal.schedule.application.EntryFilter;
import tech.brunobrito.gestorpessoal.schedule.application.EntryPage;
import tech.brunobrito.gestorpessoal.schedule.application.EntryResponse;
import tech.brunobrito.gestorpessoal.schedule.application.EntrySituation;
import tech.brunobrito.gestorpessoal.schedule.application.ScheduleService;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryDirection;

/** Lançamentos previstos: a pagar e a receber (docs/architecture.md §10.4). */
@RestController
@RequestMapping(ScheduledEntryController.BASE_PATH)
public class ScheduledEntryController {

    static final String BASE_PATH = "/api/v1/scheduled-entries";

    private final ScheduleService scheduleService;

    public ScheduledEntryController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping
    EntryPage list(@RequestParam EntryDirection direction,
                   @RequestParam(defaultValue = "OPEN") EntrySituation situation,
                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                   @RequestParam(required = false) UUID categoryId,
                   @RequestParam(required = false) UUID accountId,
                   @RequestParam(defaultValue = "0") int page,
                   @RequestParam(defaultValue = "50") int size) {
        return scheduleService.listEntries(new EntryFilter(direction, situation, from, to, categoryId, accountId),
                page, size);
    }

    /** Sugestão de quitação ao lançar uma receita ou despesa (RN-19). */
    @GetMapping("/matches")
    List<EntryResponse> matches(@RequestParam EntryDirection direction, @RequestParam BigDecimal amount,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                LocalDate date) {
        return scheduleService.matches(direction, amount, date);
    }

    @GetMapping("/{id}")
    EntryResponse get(@PathVariable UUID id) {
        return scheduleService.getEntry(id);
    }

    @PostMapping
    ResponseEntity<EntryResponse> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EntryRequest request) {
        EntryResponse entry = scheduleService.createEntry(UUID.fromString(jwt.getSubject()), request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + entry.id())).body(entry);
    }

    @PutMapping("/{id}")
    EntryResponse update(@PathVariable UUID id, @Valid @RequestBody EntryRequest request) {
        return scheduleService.updateEntry(id, request.toCommand());
    }

    @PostMapping("/{id}/cancel")
    EntryResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelEntryRequest request) {
        return scheduleService.cancelEntry(id, request.reason());
    }
}
