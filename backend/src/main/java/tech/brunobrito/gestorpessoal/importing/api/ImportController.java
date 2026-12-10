package tech.brunobrito.gestorpessoal.importing.api;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tech.brunobrito.gestorpessoal.importing.application.ImportBatchResponse;
import tech.brunobrito.gestorpessoal.importing.application.ImportMappingCommand;
import tech.brunobrito.gestorpessoal.importing.application.ImportRowCommand;
import tech.brunobrito.gestorpessoal.importing.application.ImportService;

/** Importação de extrato do tenant ativo (docs/architecture.md §10.9). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping(ImportController.BASE_PATH)
public class ImportController {

    static final String BASE_PATH = "/api/v1/imports";

    private final ImportService service;

    public ImportController(ImportService service) {
        this.service = service;
    }

    @GetMapping
    List<ImportBatchResponse> list() {
        return service.list();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ImportBatchResponse> upload(@AuthenticationPrincipal Jwt jwt,
                                               @RequestParam(value = "file", required = false) MultipartFile file,
                                               @RequestParam(value = "accountId", required = false) String accountId)
            throws IOException {
        ImportBatchResponse batch = service.upload(UUID.fromString(jwt.getSubject()),
                file == null ? null : file.getOriginalFilename(), file == null ? null : file.getBytes(), accountId);
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + batch.id())).body(batch);
    }

    @GetMapping("/{id}")
    ImportBatchResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}/mapping")
    ImportBatchResponse map(@PathVariable UUID id, @RequestBody ImportMappingCommand command) {
        return service.map(id, command);
    }

    @PatchMapping("/{id}/rows/{rowId}")
    ImportBatchResponse updateRow(@PathVariable UUID id, @PathVariable UUID rowId,
                                  @RequestBody ImportRowCommand command) {
        return service.updateRow(id, rowId, command);
    }

    @PostMapping("/{id}/confirm")
    ImportBatchResponse confirm(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.confirm(UUID.fromString(jwt.getSubject()), id);
    }

    @PostMapping("/{id}/cancel")
    ImportBatchResponse cancel(@PathVariable UUID id) {
        return service.cancel(id);
    }
}
