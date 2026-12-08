package tech.brunobrito.gestorpessoal.category;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.support.Entries;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;
import tech.brunobrito.gestorpessoal.support.ReferencingTable;

/** API de categorias (docs/architecture.md §10.2, RN-02, RN-62, RN-70). */
class CategoryApiTest extends IntegrationTest {

    private static final String CATEGORIES = "/api/v1/categories";

    @Autowired
    Environment env;

    private record Session(RegisteredUser user, String tenant) {
        UUID tenantId() {
            return UUID.fromString(tenant);
        }
    }

    private Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        return new Session(user, tenantOf(user));
    }

    private MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    private static Map<String, Object> category(String name, String type, String color, String icon) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("type", type);
        body.put("color", color);
        body.put("icon", icon);
        return body;
    }

    private String create(Session s, String name, String type) {
        MvcTestResult result = send(s, HttpMethod.POST, CATEGORIES, category(name, type, "#3E7CB1", "tag"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return json(result, "$.id");
    }

    /** Lança uma despesa de 10,00 com a categoria, numa conta nova. */
    private void useInExpense(Session s, String categoryId) {
        MvcTestResult account = send(s, HttpMethod.POST, "/api/v1/accounts",
                Map.of("name", "Conta " + UUID.randomUUID(), "type", "BANK"));
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/transactions",
                movement("EXPENSE", json(account, "$.id"), null, categoryId, "10.00"));
        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void typeCannotChangeOnceUsed() {
        Session s = newSession("Ana");
        String id = create(s, "Pets", "EXPENSE");
        useInExpense(s, id);

        MvcTestResult changedType = send(s, HttpMethod.PUT, CATEGORIES + "/" + id, category("Pets", "INCOME", "#3E7CB1", "tag"));
        assertThat(changedType).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(changedType, "$.title")).isEqualTo("Categoria em uso");
        assertThat((String) json(changedType, "$.errors.type"))
                .isEqualTo("Esta categoria já está em uso; o tipo não pode mudar.");

        MvcTestResult renamed = send(s, HttpMethod.PUT, CATEGORIES + "/" + id, category("Bichos", "EXPENSE", "#3E7CB1", "tag"));
        assertThat(renamed).hasStatus(HttpStatus.OK);
    }

    @Test
    void categoryWithTransactionsCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Pets", "EXPENSE");
        useInExpense(s, id);

        MvcTestResult result = send(s, HttpMethod.DELETE, CATEGORIES + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Categoria em uso");
    }

    /** Cadastra um lançamento a pagar de 10,00 com a categoria (docs/architecture.md §10.4). */
    private void useInPayable(Session s, String categoryId) {
        MvcTestResult result = send(s, HttpMethod.POST, "/api/v1/scheduled-entries",
                Entries.entry("OUT", "Ração", "10.00", java.time.LocalDate.now(clock), categoryId));
        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    /** Um lançamento previsto também usa a categoria: o tipo não muda (RN-02, RN-18). */
    @Test
    void typeCannotChangeOnceUsedByAnEntry() {
        Session s = newSession("Ana");
        String id = create(s, "Pets", "EXPENSE");
        useInPayable(s, id);

        MvcTestResult changedType = send(s, HttpMethod.PUT, CATEGORIES + "/" + id, category("Pets", "INCOME", "#3E7CB1", "tag"));

        assertThat(changedType).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(changedType, "$.errors.type"))
                .isEqualTo("Esta categoria já está em uso; o tipo não pode mudar.");
    }

    @Test
    void categoryUsedByAnEntryCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Pets", "EXPENSE");
        useInPayable(s, id);

        MvcTestResult result = send(s, HttpMethod.DELETE, CATEGORIES + "/" + id, null);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(result, "$.title")).isEqualTo("Categoria em uso");
    }

    /** Uma regra conta como uso mesmo antes de gerar lançamento (início depois do horizonte). */
    @Test
    void categoryUsedByARuleKeepsItsTypeAndIsNotDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Pets", "EXPENSE");
        MvcTestResult rule = send(s, HttpMethod.POST, "/api/v1/recurrences", tech.brunobrito.gestorpessoal.support.Entries
                .recurrence("OUT", "Ração", "90", id, "MONTHLY", 1, java.time.LocalDate.now().plusYears(1)));
        assertThat(rule).hasStatus(HttpStatus.CREATED);

        MvcTestResult changedType = send(s, HttpMethod.PUT, CATEGORIES + "/" + id, category("Pets", "INCOME", "#3E7CB1", "tag"));
        MvcTestResult deleted = send(s, HttpMethod.DELETE, CATEGORIES + "/" + id, null);

        assertThat(changedType).hasStatus(HttpStatus.CONFLICT);
        assertThat(deleted).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(deleted, "$.title")).isEqualTo("Categoria em uso");
    }

    @Test
    void createsCategory() {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, CATEGORIES, category("Pets", "EXPENSE", "#C2416B", "dog"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        String id = json(result, "$.id");
        assertThat(result.getResponse().getHeader("Location")).endsWith(CATEGORIES + "/" + id);
        assertThat((String) json(result, "$.name")).isEqualTo("Pets");
        assertThat((String) json(result, "$.type")).isEqualTo("EXPENSE");
        assertThat((String) json(result, "$.color")).isEqualTo("#C2416B");
        assertThat((String) json(result, "$.icon")).isEqualTo("dog");
        assertThat((Boolean) json(result, "$.active")).isTrue();
        List<String> ids = json(send(s, HttpMethod.GET, CATEGORIES, null), "$[*].id");
        assertThat(ids).hasSize(15).contains(id);
    }

    @Test
    void sameNameIsAllowedInTheOtherType() {
        Session s = newSession("Ana");
        create(s, "Freela", "EXPENSE");
        create(s, "Freela", "INCOME");

        MvcTestResult income = send(s, HttpMethod.POST, CATEGORIES, category(" freela ", "INCOME", "#3E7CB1", "tag"));
        assertThat(income).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(income, "$.title")).isEqualTo("Nome já usado");
        assertThat((String) json(income, "$.errors.name")).isEqualTo("Já existe uma categoria de receita com esse nome.");

        MvcTestResult expense = send(s, HttpMethod.POST, CATEGORIES, category("moradia", "EXPENSE", "#3E7CB1", "tag"));
        assertThat(expense).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(expense, "$.errors.name")).isEqualTo("Já existe uma categoria de despesa com esse nome.");
    }

    static Stream<Arguments> invalidCategories() {
        return Stream.of(
                Arguments.of(category("  ", "EXPENSE", "#3E7CB1", "tag"), "name"),
                Arguments.of(category("x".repeat(61), "EXPENSE", "#3E7CB1", "tag"), "name"),
                Arguments.of(category("Pets", null, "#3E7CB1", "tag"), "type"),
                Arguments.of(category("Pets", "EXPENSE", "red", "tag"), "color"),
                Arguments.of(category("Pets", "EXPENSE", "#3E7CB1", "Dog!"), "icon"),
                Arguments.of(category("Pets", "EXPENSE", "#3E7CB1", null), "icon"));
    }

    @ParameterizedTest
    @MethodSource("invalidCategories")
    void rejectsInvalidInput(Map<String, Object> body, String field) {
        Session s = newSession("Ana");

        MvcTestResult result = send(s, HttpMethod.POST, CATEGORIES, body);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) json(result, "$.errors." + field)).isNotBlank();
        List<String> ids = json(send(s, HttpMethod.GET, CATEGORIES, null), "$[*].id");
        assertThat(ids).hasSize(14);
    }

    @Test
    void updateCanChangeTypeWhileUnused() {
        Session s = newSession("Ana");
        String id = create(s, "Bicos", "EXPENSE");

        MvcTestResult result = send(s, HttpMethod.PUT, CATEGORIES + "/" + id,
                category("Bicos e freelas", "INCOME", "#4AA37C", "briefcase"));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((String) json(result, "$.name")).isEqualTo("Bicos e freelas");
        assertThat((String) json(result, "$.type")).isEqualTo("INCOME");
        assertThat((String) json(result, "$.color")).isEqualTo("#4AA37C");
        assertThat((String) json(result, "$.icon")).isEqualTo("briefcase");
    }

    @Test
    void otherTenantsCategoryIsNotFound() {
        Session a = newSession("Ana");
        Session b = newSession("Bruno");
        String foreign = CATEGORIES + "/" + create(b, "Do Bruno", "EXPENSE");

        for (MvcTestResult result : List.of(
                send(a, HttpMethod.GET, foreign, null),
                send(a, HttpMethod.PUT, foreign, category("Roubada", "EXPENSE", "#3E7CB1", "tag")),
                send(a, HttpMethod.POST, foreign + "/archive", null),
                send(a, HttpMethod.POST, foreign + "/reactivate", null),
                send(a, HttpMethod.DELETE, foreign, null),
                send(a, HttpMethod.GET, CATEGORIES + "/" + UUID.randomUUID(), null))) {
            assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
            assertThat((String) json(result, "$.title")).isEqualTo("Categoria não encontrada");
        }

        MvcTestResult intact = send(b, HttpMethod.GET, foreign, null);
        assertThat((String) json(intact, "$.name")).isEqualTo("Do Bruno");
        assertThat((Boolean) json(intact, "$.active")).isTrue();
    }

    @Test
    void archiveAndReactivateAreIdempotentAndAudited() {
        Session s = newSession("Ana");
        String id = create(s, "Assinaturas", "EXPENSE");
        String uri = CATEGORIES + "/" + id;

        MvcTestResult archived = send(s, HttpMethod.POST, uri + "/archive", null);
        assertThat(archived).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(archived, "$.active")).isFalse();
        assertThat(send(s, HttpMethod.POST, uri + "/archive", null)).hasStatus(HttpStatus.OK);

        MvcTestResult edit = send(s, HttpMethod.PUT, uri, category("Assinaturas", "EXPENSE", "#3E7CB1", "tag"));
        assertThat(edit).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) json(edit, "$.title")).isEqualTo("Categoria arquivada");
        assertThat((String) json(edit, "$.detail")).isEqualTo("Reative a categoria para editá-la.");

        MvcTestResult reactivated = send(s, HttpMethod.POST, uri + "/reactivate", null);
        assertThat(reactivated).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(reactivated, "$.active")).isTrue();
        assertThat(send(s, HttpMethod.POST, uri + "/reactivate", null)).hasStatus(HttpStatus.OK);

        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("ARCHIVE", "REACTIVATE");
    }

    @Test
    void deletesUnusedCategory() {
        Session s = newSession("Ana");
        String id = create(s, "Temporária", "EXPENSE");

        assertThat(send(s, HttpMethod.DELETE, CATEGORIES + "/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(send(s, HttpMethod.GET, CATEGORIES + "/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).containsExactly("DELETE");
    }

    @Test
    void referencedCategoryCannotBeDeleted() {
        Session s = newSession("Ana");
        String id = create(s, "Usada", "EXPENSE");

        try (ReferencingTable refs = ReferencingTable.create(env, "categories")) {
            refs.insert(s.tenantId(), UUID.fromString(id));

            MvcTestResult result = send(s, HttpMethod.DELETE, CATEGORIES + "/" + id, null);

            assertThat(result).hasStatus(HttpStatus.CONFLICT);
            assertThat((String) json(result, "$.title")).isEqualTo("Categoria em uso");
            assertThat((String) json(result, "$.detail"))
                    .isEqualTo("Esta categoria já está em uso. Arquive-a em vez de excluir.");
            assertThat(send(s, HttpMethod.GET, CATEGORIES + "/" + id, null)).hasStatus(HttpStatus.OK);
        }
    }

    @Test
    void archiveWaitsForConcurrentChangeAndAuditsOnlyRealChanges() throws Exception {
        Session s = newSession("Ana");
        String id = create(s, "Assinaturas", "EXPENSE");

        // outra requisição já arquivou a categoria e ainda não terminou (clique duplo, outra aba)
        MvcTestResult result = whileRowIsHeld(s.tenantId(), "update categories set is_active = false where id = ?",
                UUID.fromString(id), () -> send(s, HttpMethod.POST, CATEGORIES + "/" + id + "/archive", null));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat((Boolean) json(result, "$.active")).isFalse();
        assertThat(auditActions(s.tenantId(), UUID.fromString(id))).isEmpty();
    }
}
