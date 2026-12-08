package tech.brunobrito.gestorpessoal.support;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** Corpos de requisição de movimentação para os testes (POST/PUT /api/v1/transactions). */
public final class Movements {

    private Movements() {
    }

    /** Movimentação com descrição "Mercado" e data padrão (hoje); campos nulos vão como {@code null} no JSON. */
    public static Map<String, Object> movement(String type, String accountId, String destinationId, String categoryId,
                                               String amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        body.put("accountId", accountId);
        body.put("destinationAccountId", destinationId);
        body.put("categoryId", categoryId);
        body.put("amount", amount);
        body.put("description", "Mercado");
        return body;
    }

    /** Saldo inicial da conta (RN-03), com data padrão (hoje) e sem descrição: a gravada é sempre "Saldo inicial". */
    public static Map<String, Object> opening(String accountId, String amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "OPENING_BALANCE");
        body.put("accountId", accountId);
        body.put("amount", amount);
        return body;
    }

    /** O mesmo corpo, com a data informada. */
    public static Map<String, Object> on(Map<String, Object> body, LocalDate date) {
        body.put("date", date.toString());
        return body;
    }
}
