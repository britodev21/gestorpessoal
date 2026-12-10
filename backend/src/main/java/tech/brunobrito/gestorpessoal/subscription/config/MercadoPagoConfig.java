package tech.brunobrito.gestorpessoal.subscription.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tech.brunobrito.gestorpessoal.subscription.application.MercadoPagoClient;
import tech.brunobrito.gestorpessoal.subscription.infrastructure.HttpMercadoPagoClient;

/** O cliente do Mercado Pago; sem {@code MP_ACCESS_TOKEN}, o pagamento fica indisponível (RN-146). */
@Configuration(proxyBeanMethods = false)
public class MercadoPagoConfig {

    @Bean
    MercadoPagoClient mercadoPagoClient(@Value("${app.mercadopago.base-url:https://api.mercadopago.com}") String baseUrl,
                                        @Value("${app.mercadopago.access-token:}") String accessToken) {
        return new HttpMercadoPagoClient(baseUrl, accessToken);
    }
}
