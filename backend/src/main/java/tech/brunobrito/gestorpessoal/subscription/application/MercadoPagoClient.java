package tech.brunobrito.gestorpessoal.subscription.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/** As chamadas à API de assinaturas do Mercado Pago (preapproval), RN-143 a RN-146. */
public interface MercadoPagoClient {

    /** A assinatura criada e o link onde a pessoa paga. */
    record Checkout(String id, String initPoint) {
    }

    /**
     * A assinatura como o Mercado Pago a vê: {@code status} é "pending", "authorized", "paused" ou "cancelled";
     * {@code externalReference} é o id do espaço; {@code nextPaymentDate} pode ser nulo.
     */
    record RemoteSubscription(String id, String status, String externalReference, LocalDate nextPaymentDate) {
    }

    /** Falso sem o token de acesso: o pagamento fica indisponível (RN-146). */
    boolean isConfigured();

    Checkout createSubscription(String reason, BigDecimal monthlyAmount, String payerEmail, String externalReference,
                                String backUrl);

    RemoteSubscription getSubscription(String id);

    void cancel(String id);
}
