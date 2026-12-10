package tech.brunobrito.gestorpessoal.card.application;

import java.util.Map;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** Erros de negócio dos cartões e das faturas (docs/architecture.md §10.6, RN-90 a RN-99). */
public class CardException extends ApiException {

    private CardException(HttpStatus status, String title, String detail, Map<String, String> fieldErrors) {
        super(status, title, detail, fieldErrors);
    }

    static CardException notFound() {
        return new CardException(HttpStatus.NOT_FOUND, "Cartão não encontrado", "O cartão não existe.", Map.of());
    }

    static CardException invoiceNotFound() {
        return new CardException(HttpStatus.NOT_FOUND, "Fatura não encontrada",
                "Este cartão não tem fatura nesse mês.", Map.of());
    }

    /** A compra cairia numa fatura já paga (RN-97); estornos ficam para depois do MVP. */
    static CardException paidInvoice(String monthLabel) {
        return new CardException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.",
                Map.of("date", "Esta compra cairia na fatura de " + monthLabel + ", que já está paga."));
    }

    /** Cancelar a compra deixaria a fatura abaixo do que já foi pago nela (RN-97). */
    static CardException invalid(Map<String, String> errors) {
        return new CardException(HttpStatus.BAD_REQUEST, "Dados inválidos", "Verifique os campos destacados.", errors);
    }

    static CardException paidForCharge(String monthLabel) {
        return new CardException(HttpStatus.CONFLICT, "Fatura já paga", "A fatura de " + monthLabel
                + " já está paga. Lance o encargo em outra fatura.", Map.of());
    }

    static CardException stillOpen(String monthLabel) {
        return new CardException(HttpStatus.CONFLICT, "Fatura aberta", "A fatura de " + monthLabel
                + " ainda está aberta: o saldo só é levado depois do fechamento.", Map.of());
    }

    static CardException nothingToCarry(String monthLabel) {
        return new CardException(HttpStatus.CONFLICT, "Fatura sem saldo", "A fatura de " + monthLabel
                + " não tem saldo para levar.", Map.of());
    }

    static CardException nextPaid(String monthLabel) {
        return new CardException(HttpStatus.CONFLICT, "Fatura seguinte paga", "A fatura de " + monthLabel
                + " já está paga: não dá para levar o saldo para ela.", Map.of());
    }

    static CardException belowPaid(String monthLabel) {
        return new CardException(HttpStatus.CONFLICT, "Fatura já paga", "Cancelar esta compra deixaria a fatura de "
                + monthLabel + " abaixo do que já foi pago nela.", Map.of());
    }
}
