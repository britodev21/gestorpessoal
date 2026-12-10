package tech.brunobrito.gestorpessoal.importing.domain;

import java.util.List;

/** As linhas lidas de um arquivo, cada uma com o texto das células, sem as linhas em branco. */
public record SheetData(List<List<String>> rows) {

    public SheetData {
        rows = List.copyOf(rows);
    }
}
