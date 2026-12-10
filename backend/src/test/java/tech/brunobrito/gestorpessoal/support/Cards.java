package tech.brunobrito.gestorpessoal.support;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** Corpos de requisição de cartões e compras no cartão (docs/architecture.md §10.6). */
public final class Cards {

    public static final String CARDS = "/api/v1/credit-cards";

    private Cards() {
    }

    /** Cartão com os dados informados; campos nulos vão como {@code null} no JSON. */
    public static Map<String, Object> card(String name, String brand, String limit, Integer closingDay,
                                           Integer dueDay) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("brand", brand);
        body.put("creditLimit", limit);
        body.put("closingDay", closingDay);
        body.put("dueDay", dueDay);
        return body;
    }

    /** "Nubank", Mastercard, limite 5000, fecha dia 3 e vence dia 10. */
    public static Map<String, Object> nubank() {
        return card("Nubank", "MASTERCARD", "5000", 3, 10);
    }

    /** Compra (despesa na conta do cartão) com a descrição "Mercado"; {@code installments} nulo = à vista. */
    public static Map<String, Object> purchase(String accountId, String categoryId, String amount, LocalDate date,
                                               Integer installments) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "EXPENSE");
        body.put("accountId", accountId);
        body.put("categoryId", categoryId);
        body.put("amount", amount);
        body.put("date", date.toString());
        body.put("description", "Mercado");
        body.put("installmentCount", installments);
        return body;
    }
}
