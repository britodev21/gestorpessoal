package tech.brunobrito.gestorpessoal.importing;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * Base dos testes da importação (docs/architecture.md §10.9). Hoje é 10/12/2026 em Campo Grande; cada sessão tem um
 * usuário com o "Banco" (BANK) e a "Carteira" (WALLET).
 */
abstract class ImportScenario extends IntegrationTest {

    static final String IMPORTS = "/api/v1/imports";

    record Session(RegisteredUser user, String tenant, String bank, String wallet) {
    }

    @BeforeEach
    void fixClock() {
        clock.set(Instant.parse("2026-12-10T15:00:00Z"));
    }

    Session newSession(String name) {
        RegisteredUser user = registerUser(name);
        String tenant = tenantOf(user);
        String bank = json(call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Banco", "type", "BANK")), "$.id");
        String wallet = json(call(HttpMethod.POST, "/api/v1/accounts", user, tenant,
                Map.of("name", "Carteira", "type", "WALLET")), "$.id");
        return new Session(user, tenant, bank, wallet);
    }

    MvcTestResult send(Session s, HttpMethod method, String uri, Object body) {
        return call(method, uri, s.user(), s.tenant(), body);
    }

    MvcTestResult upload(Session s, String accountId, String fileName, byte[] bytes) {
        return mvc.post().uri(IMPORTS).multipart()
                .file(new MockMultipartFile("file", fileName, "application/octet-stream", bytes))
                .param("accountId", accountId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + s.user().accessToken())
                .header("X-Tenant-Id", s.tenant())
                .exchange();
    }

    /** Envia o CSV para o Banco e devolve o id do lote. */
    String uploaded(Session s, String... lines) {
        return json(upload(s, s.bank(), "extrato.csv", csv(lines)), "$.id");
    }

    static byte[] csv(String... lines) {
        return (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    /** Mapeamento com cabeçalho e uma coluna de valor com sinal. */
    static Map<String, Object> mapping(Integer date, Integer description, Integer amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("hasHeader", true);
        body.put("dateColumn", date);
        body.put("descriptionColumn", description);
        body.put("amountColumn", amount);
        body.put("debitColumn", null);
        body.put("creditColumn", null);
        return body;
    }

    MvcTestResult map(Session s, String batchId, Map<String, Object> mapping) {
        return send(s, HttpMethod.PUT, IMPORTS + "/" + batchId + "/mapping", mapping);
    }

    /** Envia "Data;Histórico;Valor" com as linhas e mapeia: devolve o id do lote pronto para a revisão. */
    String ready(Session s, String... dataLines) {
        String[] lines = new String[dataLines.length + 1];
        lines[0] = "Data;Histórico;Valor";
        System.arraycopy(dataLines, 0, lines, 1, dataLines.length);
        String id = uploaded(s, lines);
        map(s, id, mapping(0, 1, 2));
        return id;
    }
}
