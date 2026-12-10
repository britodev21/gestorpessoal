package tech.brunobrito.gestorpessoal.support;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Corpos de requisição de lançamentos previstos e quitações para os testes (docs/architecture.md §10.4). */
public final class Entries {

    private Entries() {
    }

    /** Lançamento previsto sem conta prevista, emissão nem observações; campos nulos vão como {@code null}. */
    public static Map<String, Object> entry(String direction, String description, String amount, LocalDate dueDate,
                                            String categoryId) {
        Map<String, Object> body = new HashMap<>();
        body.put("direction", direction);
        body.put("description", description);
        body.put("amount", amount);
        body.put("dueDate", dueDate == null ? null : dueDate.toString());
        body.put("categoryId", categoryId);
        return body;
    }

    /** Regra de recorrência sem conta prevista e sem fim (docs/architecture.md §10.5). */
    public static Map<String, Object> recurrence(String direction, String description, String amount,
                                                 String categoryId, String frequency, int interval, LocalDate start) {
        Map<String, Object> body = new HashMap<>();
        body.put("direction", direction);
        body.put("description", description);
        body.put("amount", amount);
        body.put("categoryId", categoryId);
        body.put("frequency", frequency);
        body.put("intervalCount", interval);
        body.put("startDate", start == null ? null : start.toString());
        return body;
    }

    /** Parcelamento pelo valor total, sem conta prevista. */
    public static Map<String, Object> plan(String description, String total, int count, LocalDate firstDue,
                                           String categoryId) {
        Map<String, Object> body = new HashMap<>();
        body.put("description", description);
        body.put("totalAmount", total);
        body.put("installmentCount", count);
        body.put("firstDueDate", firstDue == null ? null : firstDue.toString());
        body.put("categoryId", categoryId);
        return body;
    }

    /** Uma alocação de quitação, sem juros nem desconto. */
    public static Map<String, Object> allocation(String entryId, String amount) {
        Map<String, Object> body = new HashMap<>();
        body.put("scheduledEntryId", entryId);
        body.put("amount", amount);
        return body;
    }

    /** Quitação na conta, com data padrão (hoje) e a descrição "Pagamento". */
    public static Map<String, Object> settlement(String accountId, List<Map<String, Object>> allocations) {
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", accountId);
        body.put("description", "Pagamento");
        body.put("allocations", allocations);
        return body;
    }
}
