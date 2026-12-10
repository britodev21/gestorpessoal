package tech.brunobrito.gestorpessoal.card;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.card;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/** Cadastro e edição do cartão (docs/architecture.md §10.6, RN-90, RN-92, RN-70). */
class CreditCardApiTest extends IntegrationTest {

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    /** 15/01/2027, 11:00 em Campo Grande. */
    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2027-01-15T15:00:00Z"));
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private String create(Session s, Map<String, Object> body) {
        MvcTestResult result = send(s, HttpMethod.POST, CARDS, body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    private static String fieldError(MvcTestResult result, String field) {
        return json(result, "$.errors['" + field + "']");
    }

    private String audited(Session s, UUID entityId, String side, String key) {
        return TenantContextHolder.callInTenant(s.tenantId(), () -> tx.execute(status -> jdbc.queryForObject(
                "select changes -> '" + side + "' ->> '" + key + "' from audit_logs where entity_id = ? "
                        + "order by created_at desc, id desc limit 1", String.class, entityId)));
    }

    @Test
    void createsCardAsCreditCardAccount() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, CARDS, nubank());

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        String accountId = json(result, "$.accountId");
        assertThat(result.getResponse().getHeader("Location")).endsWith(CARDS + "/" + id);
        assertThat((String) json(result, "$.name")).isEqualTo("Nubank");
        assertThat((String) json(result, "$.brand")).isEqualTo("MASTERCARD");
        assertThat((String) json(result, "$.creditLimit")).isEqualTo("5000.00");
        assertThat((Integer) json(result, "$.closingDay")).isEqualTo(3);
        assertThat((Integer) json(result, "$.dueDay")).isEqualTo(10);
        assertThat((Boolean) json(result, "$.active")).isTrue();

        MvcTestResult account = send(s, HttpMethod.GET, "/api/v1/accounts/" + accountId, null);
        assertThat((String) json(account, "$.type")).isEqualTo("CREDIT_CARD");
        assertThat((String) json(account, "$.balance")).isEqualTo("0.00");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE");
        assertThat(audited(s, UUID.fromString(id), "after", "closingDay")).isEqualTo("3");
    }

    @Test
    void listShowsAvailableAndCurrentInvoice() {
        Session s = newSession("Ana");
        create(s, nubank());
        create(s, card("Inter", "ELO", "800.50", 28, 5));

        MvcTestResult result = send(s, HttpMethod.GET, CARDS, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((List<String>) json(result, "$[*].name")).containsExactly("Inter", "Nubank");
        assertThat((String) json(result, "$[1].available")).isEqualTo("5000.00");
        // compra hoje (15/01) cai na fatura de fevereiro, que fecha 03/02
        assertThat((String) json(result, "$[1].currentInvoice.month")).isEqualTo("2027-02");
        assertThat((String) json(result, "$[1].currentInvoice.closingDate")).isEqualTo("2027-02-03");
        assertThat((String) json(result, "$[1].currentInvoice.dueDate")).isEqualTo("2027-02-10");
        assertThat((String) json(result, "$[1].currentInvoice.totalAmount")).isEqualTo("0.00");
        assertThat((String) json(result, "$[1].currentInvoice.status")).isEqualTo("OPEN");
        assertThat((Object) json(result, "$[1].currentInvoice.entryId")).isNull();
        // fecha 28, vence 5: a fatura de fevereiro fecha 28/01 e vence 05/02
        assertThat((String) json(result, "$[0].currentInvoice.month")).isEqualTo("2027-02");
        assertThat((String) json(result, "$[0].currentInvoice.closingDate")).isEqualTo("2027-01-28");
        assertThat((String) json(result, "$[0].available")).isEqualTo("800.50");
    }

    @Test
    void getOneHasNoInvoicesYet() {
        Session s = newSession("Ana");
        String id = create(s, nubank());

        MvcTestResult result = send(s, HttpMethod.GET, CARDS + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((List<Object>) json(result, "$.invoices")).isEmpty();
        assertThat((String) json(result, "$.currentInvoice.month")).isEqualTo("2027-02");
    }

    @Test
    void validationErrors() {
        Session s = newSession("Ana");

        MvcTestResult empty = send(s, HttpMethod.POST, CARDS, card(" ", null, null, null, null));
        assertThat(empty).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(empty, "name")).isEqualTo("Informe o nome.");
        assertThat(fieldError(empty, "brand")).isEqualTo("Escolha a bandeira.");
        assertThat(fieldError(empty, "creditLimit")).isEqualTo("Informe o limite.");
        assertThat(fieldError(empty, "closingDay")).isEqualTo("Informe o dia de fechamento.");
        assertThat(fieldError(empty, "dueDay")).isEqualTo("Informe o dia de vencimento.");

        MvcTestResult wrong = send(s, HttpMethod.POST, CARDS, card("x".repeat(101), "VISA", "-1", 0, 32));
        assertThat(wrong).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(fieldError(wrong, "name")).isEqualTo("Use no máximo 100 caracteres.");
        assertThat(fieldError(wrong, "creditLimit")).isEqualTo("O limite não pode ser negativo.");
        assertThat(fieldError(wrong, "closingDay")).isEqualTo("Use um dia de 1 a 31.");
        assertThat(fieldError(wrong, "dueDay")).isEqualTo("Use um dia de 1 a 31.");

        MvcTestResult digits = send(s, HttpMethod.POST, CARDS, card("Nubank", "VISA", "10.123", 1, 31));
        assertThat(fieldError(digits, "creditLimit")).isEqualTo("Use até 13 dígitos e 2 casas decimais.");
    }

    @Test
    void duplicateNameWithAnotherAccount() {
        Session s = newSession("Ana");
        assertThat(send(s, HttpMethod.POST, "/api/v1/accounts", Map.of("name", "Nubank", "type", "BANK")))
                .hasStatus(HttpStatus.CREATED);

        MvcTestResult result = send(s, HttpMethod.POST, CARDS, card("nubank", "VISA", "100", 3, 10));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(fieldError(result, "name")).isEqualTo("Já existe uma conta com esse nome.");
        assertThat((List<Object>) json(send(s, HttpMethod.GET, CARDS, null), "$")).isEmpty();
    }

    @Test
    void updateChangesDaysAndRenamesAccount() {
        Session s = newSession("Ana");
        String id = create(s, nubank());

        MvcTestResult result = send(s, HttpMethod.PUT, CARDS + "/" + id, card("Roxinho", "VISA", "6000", 10, 17));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.name")).isEqualTo("Roxinho");
        assertThat((String) json(result, "$.creditLimit")).isEqualTo("6000.00");
        assertThat((String) json(result, "$.currentInvoice.closingDate")).isEqualTo("2027-02-10");
        String accountId = json(result, "$.accountId");
        assertThat((String) json(send(s, HttpMethod.GET, "/api/v1/accounts/" + accountId, null), "$.name"))
                .isEqualTo("Roxinho");
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("CREATE", "UPDATE");
        assertThat(audited(s, UUID.fromString(id), "before", "closingDay")).isEqualTo("3");
        assertThat(audited(s, UUID.fromString(id), "after", "closingDay")).isEqualTo("10");
        assertThat(audited(s, UUID.fromString(id), "after", "name")).isEqualTo("Roxinho");
    }

    @Test
    void renamingToAnotherAccountNameConflicts() {
        Session s = newSession("Ana");
        String id = create(s, nubank());
        create(s, card("Inter", "ELO", "100", 3, 10));

        MvcTestResult result = send(s, HttpMethod.PUT, CARDS + "/" + id, card("INTER", "VISA", "100", 3, 10));

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(fieldError(result, "name")).isEqualTo("Já existe uma conta com esse nome.");
    }

    @Test
    void archivedCardIsNotEdited() {
        Session s = newSession("Ana");
        String id = create(s, nubank());
        String accountId = json(send(s, HttpMethod.GET, CARDS + "/" + id, null), "$.accountId");
        assertThat(send(s, HttpMethod.POST, "/api/v1/accounts/" + accountId + "/archive", null))
                .hasStatus(HttpStatus.OK);

        assertThat((Boolean) json(send(s, HttpMethod.GET, CARDS + "/" + id, null), "$.active")).isFalse();
        MvcTestResult result = send(s, HttpMethod.PUT, CARDS + "/" + id, nubank());
        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Conta arquivada");
    }

    @Test
    void unknownCardAndMonth404() {
        Session s = newSession("Ana");
        Session other = newSession("Bia");
        String id = create(s, nubank());

        MvcTestResult unknown = send(s, HttpMethod.GET, CARDS + "/" + UUID.randomUUID(), null);
        assertThat(unknown).hasStatus(HttpStatus.NOT_FOUND);
        assertThat((String) json(unknown, "$.title")).isEqualTo("Cartão não encontrado");
        assertThat(send(other, HttpMethod.GET, CARDS + "/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(other, HttpMethod.PUT, CARDS + "/" + id, nubank())).hasStatus(HttpStatus.NOT_FOUND);

        for (String month : List.of("2027-02", "2027-13", "fevereiro")) {
            MvcTestResult invoice = send(s, HttpMethod.GET, CARDS + "/" + id + "/invoices/" + month, null);
            assertThat(invoice).hasStatus(HttpStatus.NOT_FOUND);
            assertThat((String) json(invoice, "$.title")).isEqualTo("Fatura não encontrada");
        }
    }
}
