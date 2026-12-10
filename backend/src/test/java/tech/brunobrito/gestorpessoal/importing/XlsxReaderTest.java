package tech.brunobrito.gestorpessoal.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.importing.domain.ImportFileException;
import tech.brunobrito.gestorpessoal.importing.domain.XlsxReader;

/** Leitura do XLSX (RN-51, decisão 106): só a primeira aba, datas de célula em ISO, números sem notação científica. */
class XlsxReaderTest {

    /** Uma planilha de extrato montada no teste, com uma segunda aba que não deve ser lida. */
    static byte[] statement() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Workbook workbook = new Workbook(out, "teste", "1.0");
        Worksheet sheet = workbook.newWorksheet("Extrato");
        sheet.value(0, 0, "Data");
        sheet.value(0, 1, "Histórico");
        sheet.value(0, 2, "Valor");
        sheet.value(1, 0, LocalDate.of(2026, 12, 8));
        sheet.style(1, 0).format("dd/mm/yyyy").set();
        sheet.value(1, 1, "Mercado");
        sheet.value(1, 2, -312.45);
        sheet.value(2, 0, "09/12/2026");
        sheet.value(2, 1, "Salário");
        sheet.value(2, 2, 1234567.89);
        sheet.value(4, 0, LocalDate.of(2026, 12, 10));
        sheet.style(4, 0).format("yyyy-mm-dd").set();
        sheet.value(4, 2, 7);
        Worksheet other = workbook.newWorksheet("Resumo");
        other.value(0, 0, "não ler");
        workbook.finish();
        return out.toByteArray();
    }

    @Test
    void readsTheFirstSheetWithDatesAndPlainNumbers() throws IOException {
        List<List<String>> rows = XlsxReader.read(statement()).rows();

        assertThat(rows).containsExactly(
                List.of("Data", "Histórico", "Valor"),
                List.of("2026-12-08", "Mercado", "-312.45"),
                List.of("09/12/2026", "Salário", "1234567.89"),
                List.of("2026-12-10", "", "7"));
    }

    @Test
    void refusesSomethingThatIsNotASpreadsheet() {
        assertThatThrownBy(() -> XlsxReader.read("PK isto não é uma planilha".getBytes()))
                .isInstanceOf(ImportFileException.class)
                .hasMessage("Não foi possível ler a planilha. Envie um XLSX válido ou exporte o extrato em CSV.");
    }
}
