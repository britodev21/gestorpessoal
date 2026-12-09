package tech.brunobrito.gestorpessoal.importing.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Lê um CSV de extrato (RN-51, decisão 108): UTF-8, com ou sem BOM, e ISO-8859-1 quando o arquivo não é UTF-8
 * válido. O separador é o que mais aparece na primeira linha entre {@code ;}, {@code ,} e tabulação. Aspas seguem o
 * RFC 4180 (separador, quebra de linha e aspas dobradas dentro de aspas). As células são aparadas e as linhas em
 * branco, descartadas.
 */
public final class CsvReader {

    private static final char[] SEPARATORS = {';', ',', '\t'};

    private CsvReader() {
    }

    public static SheetData read(byte[] bytes) {
        String text = decode(bytes);
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        return new SheetData(parse(text, separatorOf(text)));
    }

    private static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException notUtf8) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    /** O separador que mais aparece fora de aspas na primeira linha com conteúdo; sem nenhum, vírgula. */
    private static char separatorOf(String text) {
        int[] counts = new int[SEPARATORS.length];
        boolean quoted = false;
        boolean content = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && (c == '\n' || c == '\r')) {
                if (content) {
                    break;
                }
            } else if (!quoted) {
                for (int s = 0; s < SEPARATORS.length; s++) {
                    if (c == SEPARATORS[s]) {
                        counts[s]++;
                    }
                }
                if (!Character.isWhitespace(c)) {
                    content = true;
                }
            }
        }
        int best = 0;
        for (int s = 1; s < SEPARATORS.length; s++) {
            if (counts[s] > counts[best]) {
                best = s;
            }
        }
        return counts[best] == 0 ? ',' : SEPARATORS[best];
    }

    private static List<List<String>> parse(String text, char separator) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int quoteLine = 0;
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    cell.append('"');
                    i += 2;
                    continue;
                }
                if (c == '"') {
                    quoted = false;
                } else {
                    if (c == '\n') {
                        line++;
                    }
                    cell.append(c);
                }
            } else if (c == '"' && cell.toString().isBlank()) {
                cell.setLength(0);
                quoted = true;
                quoteLine = line;
            } else if (c == separator) {
                row.add(cell.toString().strip());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                row.add(cell.toString().strip());
                cell.setLength(0);
                addIfNotBlank(rows, row);
                row = new ArrayList<>();
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                line++;
            } else {
                cell.append(c);
            }
            i++;
        }
        if (quoted) {
            throw new ImportFileException("O arquivo tem aspas sem fechar a partir da linha " + quoteLine + ".");
        }
        row.add(cell.toString().strip());
        addIfNotBlank(rows, row);
        return rows;
    }

    private static void addIfNotBlank(List<List<String>> rows, List<String> row) {
        if (row.stream().anyMatch(value -> !value.isEmpty())) {
            rows.add(List.copyOf(row));
        }
    }
}
