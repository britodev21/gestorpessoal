package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Cards.CARDS;
import static tech.brunobrito.gestorpessoal.support.Cards.nubank;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Envio do extrato (RN-50, RN-51, RN-53, RN-58) em docs/architecture.md §10.9. */
class ImportUploadTest extends ImportScenario {

    @Test
    void readsTheCsvAndSuggestsTheMapping() {
        Session s = newSession("Ana Import");

        MvcTestResult result = upload(s, s.bank(), "extrato dezembro.csv", csv("Data;Histórico;Valor",
                "08/12/2026;Mercado Bom Preço;-312,45", "05/12/2026;Salário;5.200,00"));

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo(IMPORTS + "/" + json(result, "$.id"));
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("PROCESSING");
        assertThat(result).bodyJson().extractingPath("$.fileName").isEqualTo("extrato dezembro.csv");
        assertThat(result).bodyJson().extractingPath("$.fileType").isEqualTo("CSV");
        assertThat(result).bodyJson().extractingPath("$.accountId").isEqualTo(s.bank());
        assertThat(result).bodyJson().extractingPath("$.accountName").isEqualTo("Banco");
        assertThat(result).bodyJson().extractingPath("$.columnCount").isEqualTo(3);
        assertThat(result).bodyJson().extractingPath("$.sample[1]")
                .isEqualTo(List.of("08/12/2026", "Mercado Bom Preço", "-312,45"));
        assertThat(result).bodyJson().extractingPath("$.mapping.hasHeader").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$.mapping.dateColumn").isEqualTo(0);
        assertThat(result).bodyJson().extractingPath("$.mapping.descriptionColumn").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.mapping.amountColumn").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.mapping.debitColumn").isNull();
        assertThat(result).bodyJson().extractingPath("$.rows").asArray().isEmpty();
    }

    @Test
    void readsTheFirstSheetOfAnXlsx() throws IOException {
        Session s = newSession("Bia Import");

        MvcTestResult result = upload(s, s.bank(), "extrato.xlsx", XlsxReaderTest.statement());

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.fileType").isEqualTo("XLSX");
        assertThat(result).bodyJson().extractingPath("$.sample[1]")
                .isEqualTo(List.of("2026-12-08", "Mercado", "-312.45"));
    }

    @Test
    void theSameFileForTheSameAccountOnlyOnceWhileAlive() {
        Session s = newSession("Caio Import");
        byte[] file = csv("Data;Histórico;Valor", "08/12/2026;Mercado;-10,00");
        String first = json(upload(s, s.bank(), "a.csv", file), "$.id");

        MvcTestResult again = upload(s, s.bank(), "b.csv", file);
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat(again).bodyJson().extractingPath("$.title").isEqualTo("Arquivo já enviado");
        assertThat(upload(s, s.wallet(), "a.csv", file)).hasStatus(HttpStatus.CREATED);

        assertThat(send(s, HttpMethod.POST, IMPORTS + "/" + first + "/cancel", null)).hasStatus(HttpStatus.OK);
        assertThat(upload(s, s.bank(), "a.csv", file)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void refusesCardsArchivedAndUnknownAccounts() {
        Session s = newSession("Davi Import");
        String card = json(send(s, HttpMethod.POST, CARDS, nubank()), "$.accountId");
        send(s, HttpMethod.POST, "/api/v1/accounts/" + s.wallet() + "/archive", null);
        byte[] file = csv("Data;Histórico;Valor", "08/12/2026;Mercado;-10,00");

        assertThat(upload(s, card, "a.csv", file)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.accountId").isEqualTo("Escolha uma conta que não seja cartão.");
        assertThat(upload(s, s.wallet(), "a.csv", file)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.accountId").isEqualTo("A conta está arquivada.");
        assertThat(upload(s, "0190c0de-0000-7000-8000-000000000001", "a.csv", file))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.accountId").isEqualTo("Conta não encontrada.");
        assertThat(upload(s, "nada", "a.csv", file)).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.accountId").isEqualTo("Escolha a conta do extrato.");
    }

    @Test
    void refusesFilesItCannotRead() {
        Session s = newSession("Eva Import");

        assertThat(upload(s, s.bank(), "extrato.ofx", csv("<OFX>"))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.file").isEqualTo("Envie o extrato em CSV ou XLSX.");
        assertThat(upload(s, s.bank(), "extrato.xls", csv("x"))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.file")
                .isEqualTo("Planilhas .xls antigas não são aceitas. Salve como XLSX ou exporte em CSV.");
        assertThat(upload(s, s.bank(), "extrato.xlsx", "PK quebrado".getBytes()))
                .hasStatus(HttpStatus.BAD_REQUEST).bodyJson().extractingPath("$.errors.file")
                .isEqualTo("Não foi possível ler a planilha. Envie um XLSX válido ou exporte o extrato em CSV.");
        assertThat(upload(s, s.bank(), "vazio.csv", new byte[0])).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.file").isEqualTo("O arquivo não tem linhas.");
        assertThat(upload(s, s.bank(), "aspas.csv", csv("Data;Valor", "\"08/12/2026;1"))).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().extractingPath("$.errors.file").isEqualTo("O arquivo tem aspas sem fechar a partir da linha 2.");
    }

    @Test
    void limitsTheNumberOfLines() {
        Session s = newSession("Fábio Import");
        String[] lines = new String[5002];
        Arrays.fill(lines, "08/12/2026;Café;-5,00");
        lines[0] = "Data;Histórico;Valor";

        assertThat(upload(s, s.bank(), "grande.csv", csv(lines))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.file").isEqualTo("O arquivo passa de 5.000 linhas.");
    }

    @Test
    void refusesFilesOverFiveMegabytes() {
        Session s = newSession("Gil Import");
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        Arrays.fill(big, (byte) 'a');

        MvcTestResult result = upload(s, s.bank(), "grande.csv", big);

        assertThat(result).hasStatus(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Arquivo grande demais");
    }

    @Test
    void listsTheBatchesNewestFirstAndHidesThemFromOtherTenants() {
        Session s = newSession("Hugo Import");
        Session other = newSession("Iara Import");
        String first = uploaded(s, "Data;Histórico;Valor", "08/12/2026;Mercado;-10,00");
        String second = uploaded(s, "Data;Histórico;Valor", "09/12/2026;Padaria;-5,00");

        assertThat(send(s, HttpMethod.GET, IMPORTS, null)).bodyJson().extractingPath("$[*].id")
                .isEqualTo(List.of(second, first));
        assertThat(send(other, HttpMethod.GET, IMPORTS, null)).bodyJson().extractingPath("$").asArray().isEmpty();
        assertThat(send(other, HttpMethod.GET, IMPORTS + "/" + first, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(other, HttpMethod.POST, IMPORTS + "/" + first + "/cancel", null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }
}
