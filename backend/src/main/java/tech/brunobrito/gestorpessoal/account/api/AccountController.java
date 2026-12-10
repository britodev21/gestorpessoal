package tech.brunobrito.gestorpessoal.account.api;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.account.application.AccountResponse;
import tech.brunobrito.gestorpessoal.account.application.AccountService;

/** Contas financeiras do tenant ativo (docs/architecture.md §10.2). Exige o header X-Tenant-Id. */
@RestController
@RequestMapping(AccountController.BASE_PATH)
public class AccountController {

    static final String BASE_PATH = "/api/v1/accounts";

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    List<AccountResponse> list() {
        return accountService.listAccounts();
    }

    @GetMapping("/{id}")
    AccountResponse get(@PathVariable UUID id) {
        return accountService.getAccount(id);
    }

    @PostMapping
    ResponseEntity<AccountResponse> create(@Valid @RequestBody AccountRequest request) {
        AccountResponse account = accountService.createAccount(request.toCommand());
        return ResponseEntity.created(URI.create(BASE_PATH + "/" + account.id())).body(account);
    }

    @PutMapping("/{id}")
    AccountResponse update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request) {
        return accountService.updateAccount(id, request.toCommand());
    }

    @PostMapping("/{id}/archive")
    AccountResponse archive(@PathVariable UUID id) {
        return accountService.archiveAccount(id);
    }

    @PostMapping("/{id}/reactivate")
    AccountResponse reactivate(@PathVariable UUID id) {
        return accountService.reactivateAccount(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        accountService.deleteAccount(id);
    }
}
