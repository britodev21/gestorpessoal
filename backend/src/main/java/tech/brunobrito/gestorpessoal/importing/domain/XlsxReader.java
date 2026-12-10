package tech.brunobrito.gestorpessoal.importing.domain;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.ReadingOptions;
import org.dhatim.fastexcel.reader.Row;
import org.dhatim.fastexcel.reader.Sheet;

/**
 * Lê a primeira aba de um XLSX (RN-51, decisão 106). Datas de célula viram {@code aaaa-MM-dd}; números viram texto
 * sem notação científica; o resto, o texto da célula. Linhas em branco são descartadas.
 */
public final class XlsxReader {

    private static final String UNREADABLE =
            "Não foi possível ler a planilha. Envie um XLSX válido ou exporte o extrato em CSV.";

    /** Formatos de data embutidos do Excel (ECMA-376, 18.8.30). */
    private static final Set<Integer> BUILT_IN_DATES = Set.of(14, 15, 16, 17, 22, 27, 30, 36, 45, 46, 47, 50, 57);

    private XlsxReader() {
    }

    /** Lê no máximo {@code maxRows} linhas com conteúdo; uma a mais avisa que o arquivo passou do limite. */
    public static SheetData read(byte[] bytes, int maxRows) {
        List<List<String>> rows = new ArrayList<>();
        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(bytes),
                new ReadingOptions(true, false))) {
            Sheet sheet = workbook.getFirstSheet();
            try (Stream<Row> stream = sheet.openStream()) {
                for (Row row : (Iterable<Row>) stream::iterator) {
                    List<String> cells = cellsOf(row);
                    if (cells.stream().anyMatch(value -> !value.isEmpty())) {
                        rows.add(cells);
                        if (rows.size() > maxRows) {
                            break;
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            throw new ImportFileException(UNREADABLE, ex);
        }
        return new SheetData(rows);
    }

    public static SheetData read(byte[] bytes) {
        return read(bytes, Integer.MAX_VALUE - 1);
    }

    private static List<String> cellsOf(Row row) {
        List<String> cells = new ArrayList<>();
        int last = -1;
        for (int i = 0; i < row.getCellCount(); i++) {
            String value = row.getOptionalCell(i).map(XlsxReader::textOf).orElse("").strip();
            cells.add(value);
            if (!value.isEmpty()) {
                last = i;
            }
        }
        return List.copyOf(cells.subList(0, last + 1));
    }

    private static String textOf(Cell cell) {
        return switch (cell.getType()) {
            case NUMBER -> isDate(cell)
                    ? cell.asDate().toLocalDate().toString()
                    : cell.asNumber().stripTrailingZeros().toPlainString();
            case STRING -> cell.asString();
            case BOOLEAN -> String.valueOf(cell.asBoolean());
            case FORMULA -> cell.getRawValue() == null ? "" : cell.getRawValue();
            default -> "";
        };
    }

    /** Data quando o formato é um dos de data embutidos ou tem dia ou ano fora de aspas e colchetes. */
    private static boolean isDate(Cell cell) {
        Integer id = cell.getDataFormatId();
        if (id != null && BUILT_IN_DATES.contains(id)) {
            return true;
        }
        String format = cell.getDataFormatString();
        if (format == null) {
            return false;
        }
        String plain = format.replaceAll("\"[^\"]*\"", "").replaceAll("\\[[^]]*]", "").toLowerCase();
        return plain.contains("d") || plain.contains("y");
    }
}
