package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.brunobrito.gestorpessoal.support.Entries.entry;
import static tech.brunobrito.gestorpessoal.support.Movements.movement;
import static tech.brunobrito.gestorpessoal.support.Movements.on;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Mapeamento das colunas e interpretação das linhas (RN-52, RN-52a, RN-55, decisões 102 a 105) em
 * docs/architecture.md §10.9. Hoje é 10/12/2026.
 */
class ImportMappingTest extends ImportScenario {

    private String expense(Session s, String description, String category, String amount, String date) {
        Map<String, Object> body = on(movement("EXPENSE", s.bank(), null, category, amount), LocalDate.parse(date));
        body.put("description", description);
        return json(send(s, HttpMethod.POST, "/api/v1/transactions", body), "$.id");
    }

    @Test
    void interpretsValidAndInvalidRows() {
        Session s = newSession("Ana Mapa");
        String id = uploaded(s, "Data;Histórico;Valor",
                "08/12/2026;Mercado Bom Preço;-312,45",
                "05/12/2026;Salário;5.200,00",
                "32/12/2026;Data errada;10,00",
                "11/12/2026;Amanhã;10,00",
                "09/12/2026;;10,00",
                "09/12/2026;Zero;0,00",
                "09/12/2026;Texto;abc");

        MvcTestResult result = map(s, id, mapping(0, 1, 2));

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("READY");
        assertThat(result).bodyJson().extractingPath("$.totalRows").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$.validRows").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.invalidRows").isEqualTo(5);
        assertThat(result).bodyJson().extractingPath("$.rows[0].rowNumber").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.rows[0].date").isEqualTo("2026-12-08");
        assertThat(result).bodyJson().extractingPath("$.rows[0].description").isEqualTo("Mercado Bom Preço");
        assertThat(result).bodyJson().extractingPath("$.rows[0].amount").isEqualTo("312.45");
        assertThat(result).bodyJson().extractingPath("$.rows[0].direction").isEqualTo("OUT");
        assertThat(result).bodyJson().extractingPath("$.rows[0].rowType").isEqualTo("EXPENSE");
        assertThat(result).bodyJson().extractingPath("$.rows[0].status").isEqualTo("VALID");
        assertThat(result).bodyJson().extractingPath("$.rows[0].raw")
                .isEqualTo(List.of("08/12/2026", "Mercado Bom Preço", "-312,45"));
        assertThat(result).bodyJson().extractingPath("$.rows[1].direction").isEqualTo("IN");
        assertThat(result).bodyJson().extractingPath("$.rows[1].rowType").isEqualTo("INCOME");
        assertThat(result).bodyJson().extractingPath("$.rows[2].status").isEqualTo("INVALID");
        assertThat(result).bodyJson().extractingPath("$.rows[2].errors").isEqualTo(List.of("Data inválida: \"32/12/2026\"."));
        assertThat(result).bodyJson().extractingPath("$.rows[3].errors").isEqualTo(List.of("A data está no futuro."));
        assertThat(result).bodyJson().extractingPath("$.rows[4].errors").isEqualTo(List.of("Descrição vazia."));
        assertThat(result).bodyJson().extractingPath("$.rows[5].errors").isEqualTo(List.of("O valor é zero."));
        assertThat(result).bodyJson().extractingPath("$.rows[6].errors").isEqualTo(List.of("Valor inválido: \"abc\"."));
    }

    @Test
    void readsSeparateDebitAndCreditColumns() {
        Session s = newSession("Bia Mapa");
        String id = uploaded(s, "Data;Histórico;Débito;Crédito",
                "08/12/2026;Mercado;312,45;", "05/12/2026;Salário;;5.200,00", "06/12/2026;Os dois;1,00;2,00",
                "07/12/2026;Nenhum;;");

        MvcTestResult result = map(s, id, Map.of("hasHeader", true, "dateColumn", 0, "descriptionColumn", 1,
                "debitColumn", 2, "creditColumn", 3));

        assertThat(result).bodyJson().extractingPath("$.rows[0].direction").isEqualTo("OUT");
        assertThat(result).bodyJson().extractingPath("$.rows[0].amount").isEqualTo("312.45");
        assertThat(result).bodyJson().extractingPath("$.rows[1].direction").isEqualTo("IN");
        assertThat(result).bodyJson().extractingPath("$.rows[2].errors")
                .isEqualTo(List.of("Débito e crédito preenchidos na mesma linha."));
        assertThat(result).bodyJson().extractingPath("$.rows[3].errors")
                .isEqualTo(List.of("Sem valor de débito nem de crédito."));
    }

    /**
     * Fatura de cartão: a compra vem positiva, e o estorno e o pagamento, negativos. Antes tudo entrava invertido
     * (relato do usuário em 2026-12-10); o envio já sugere a convenção, e o mapeamento a aplica.
     */
    @Test
    void readsPositiveOutflowsLikeACardStatement() {
        Session s = newSession("Edu Mapa");
        MvcTestResult upload = upload(s, s.bank(), "fatura.csv", csv("Data;Histórico;Valor",
                "08/12/2026;Mercado Bom Preço;312,45", "09/12/2026;Estorno Loja X;-20,00",
                "07/12/2026;Pagamento recebido;-500,00"));
        assertThat(upload).bodyJson().extractingPath("$.mapping.positiveIsOut").isEqualTo(true);
        Map<String, Object> body = mapping(0, 1, 2);
        body.put("positiveIsOut", true);

        MvcTestResult result = map(s, json(upload, "$.id"), body);

        assertThat(result).bodyJson().extractingPath("$.mapping.positiveIsOut").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$.rows[0].amount").isEqualTo("312.45");
        assertThat(result).bodyJson().extractingPath("$.rows[0].direction").isEqualTo("OUT");
        assertThat(result).bodyJson().extractingPath("$.rows[0].rowType").isEqualTo("EXPENSE");
        assertThat(result).bodyJson().extractingPath("$.rows[1].amount").isEqualTo("20.00");
        assertThat(result).bodyJson().extractingPath("$.rows[1].direction").isEqualTo("IN");
        assertThat(result).bodyJson().extractingPath("$.rows[1].rowType").isEqualTo("INCOME");
        assertThat(result).bodyJson().extractingPath("$.rows[2].direction").isEqualTo("IN");
    }

    /** Débito e crédito separados: a coluna dá a direção, e a convenção de sinal não se aplica. */
    @Test
    void separateColumnsIgnoreTheSignConvention() {
        Session s = newSession("Fabi Mapa");
        String id = uploaded(s, "Data;Histórico;Débito;Crédito", "08/12/2026;Mercado;312,45;");

        MvcTestResult result = map(s, id, Map.of("hasHeader", true, "dateColumn", 0, "descriptionColumn", 1,
                "debitColumn", 2, "creditColumn", 3, "positiveIsOut", true));

        assertThat(result).bodyJson().extractingPath("$.mapping.positiveIsOut").isEqualTo(false);
        assertThat(result).bodyJson().extractingPath("$.rows[0].direction").isEqualTo("OUT");
    }

    @Test
    void withoutHeaderTheFirstLineIsData() {
        Session s = newSession("Caio Mapa");
        String id = uploaded(s, "08/12/2026;Mercado;-10,00", "09/12/2026;Padaria;-5,00");

        MvcTestResult result = map(s, id, Map.of("hasHeader", false, "dateColumn", 0, "descriptionColumn", 1,
                "amountColumn", 2));

        assertThat(result).bodyJson().extractingPath("$.totalRows").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.rows[0].rowNumber").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.rows[0].description").isEqualTo("Mercado");
    }

    @Test
    void suggestsTheCategoryFromHistoryOrTheOtherCategories() {
        Session s = newSession("Davi Mapa");
        String food = categoryIdByName(s.user(), s.tenant(), "Alimentação");
        expense(s, "Mercado Bom Preço", food, "100.00", "2026-11-20");
        String id = ready(s, "08/12/2026;MERCADO  bom preco;-312,45", "08/12/2026;Padaria;-5,00",
                "05/12/2026;Freela;800,00");

        MvcTestResult result = send(s, HttpMethod.GET, IMPORTS + "/" + id, null);

        assertThat(result).bodyJson().extractingPath("$.rows[0].categoryId").isEqualTo(food);
        assertThat(result).bodyJson().extractingPath("$.rows[1].categoryId")
                .isEqualTo(categoryIdByName(s.user(), s.tenant(), "Outras despesas"));
        assertThat(result).bodyJson().extractingPath("$.rows[2].categoryId")
                .isEqualTo(categoryIdByName(s.user(), s.tenant(), "Outras receitas"));
    }

    @Test
    void suggestsTheSettlementOnlyWhenOneEntryMatches() {
        Session s = newSession("Eva Mapa");
        String salary = json(send(s, HttpMethod.POST, "/api/v1/scheduled-entries",
                entry("IN", "Salário", "5200.00", LocalDate.parse("2026-12-05"),
                        categoryIdByName(s.user(), s.tenant(), "Salário"))), "$.id");
        String rent = categoryIdByName(s.user(), s.tenant(), "Moradia");
        send(s, HttpMethod.POST, "/api/v1/scheduled-entries", entry("OUT", "Aluguel", "1500.00",
                LocalDate.parse("2026-12-05"), rent));
        send(s, HttpMethod.POST, "/api/v1/scheduled-entries", entry("OUT", "Aluguel sala", "1500.00",
                LocalDate.parse("2026-12-08"), rent));

        String id = ready(s, "06/12/2026;Pagamento salario;5.200,00", "06/12/2026;Pix aluguel;-1.500,00",
                "20/11/2026;Antigo;5.200,00");
        MvcTestResult result = send(s, HttpMethod.GET, IMPORTS + "/" + id, null);

        assertThat(result).bodyJson().extractingPath("$.rows[0].rowType").isEqualTo("SETTLEMENT");
        assertThat(result).bodyJson().extractingPath("$.rows[0].scheduledEntryId").isEqualTo(salary);
        assertThat(result).bodyJson().extractingPath("$.rows[0].categoryId").isNull();
        assertThat(result).bodyJson().extractingPath("$.rows[1].rowType").isEqualTo("EXPENSE");
        assertThat(result).bodyJson().extractingPath("$.rows[2].rowType").isEqualTo("INCOME");
    }

    @Test
    void aPossibleDuplicateComesIgnored() {
        Session s = newSession("Fábio Mapa");
        expense(s, "Mercado (lançado à mão)", categoryIdByName(s.user(), s.tenant(), "Alimentação"), "312.45",
                "2026-12-08");

        String id = ready(s, "08/12/2026;Mercado Bom Preço;-312,45", "08/12/2026;Padaria;-5,00");
        MvcTestResult result = send(s, HttpMethod.GET, IMPORTS + "/" + id, null);

        assertThat(result).bodyJson().extractingPath("$.rows[0].status").isEqualTo("IGNORED");
        assertThat(result).bodyJson().extractingPath("$.rows[0].possibleDuplicate").isEqualTo(true);
        assertThat(result).bodyJson().extractingPath("$.rows[1].status").isEqualTo("VALID");
        assertThat(result).bodyJson().extractingPath("$.rows[1].possibleDuplicate").isEqualTo(false);
    }

    @Test
    void remappingRedoesTheRows() {
        Session s = newSession("Gil Mapa");
        String id = uploaded(s, "Data;Histórico;Valor", "08/12/2026;Mercado;-10,00");

        assertThat(map(s, id, mapping(0, 2, 1))).bodyJson().extractingPath("$.rows[0].status").isEqualTo("INVALID");
        MvcTestResult again = map(s, id, mapping(0, 1, 2));

        assertThat(again).bodyJson().extractingPath("$.rows[0].status").isEqualTo("VALID");
        assertThat(again).bodyJson().extractingPath("$.rows").asArray().hasSize(1);
        assertThat(again).bodyJson().extractingPath("$.mapping.amountColumn").isEqualTo(2);
    }

    @Test
    void refusesAnIncompleteMapping() {
        Session s = newSession("Hugo Mapa");
        String id = uploaded(s, "Data;Histórico;Valor", "08/12/2026;Mercado;-10,00");

        assertThat(map(s, id, mapping(null, 1, 2))).hasStatus(HttpStatus.BAD_REQUEST).bodyJson()
                .extractingPath("$.errors.dateColumn").isEqualTo("Escolha a coluna da data.");
        assertThat(map(s, id, mapping(0, 1, null))).bodyJson().extractingPath("$.errors.amountColumn")
                .isEqualTo("Escolha a coluna do valor ou as de débito e crédito.");
        assertThat(map(s, id, mapping(0, 1, 9))).bodyJson().extractingPath("$.errors.amountColumn")
                .isEqualTo("Essa coluna não existe no arquivo.");
        assertThat(map(s, id, mapping(0, 0, 2))).bodyJson().extractingPath("$.errors.descriptionColumn")
                .isEqualTo("Use colunas diferentes para data, descrição e valor.");
        assertThat(send(s, HttpMethod.GET, IMPORTS + "/" + id, null)).bodyJson().extractingPath("$.status")
                .isEqualTo("PROCESSING");
    }
}
