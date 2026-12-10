package tech.brunobrito.gestorpessoal.shared.config;

import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    /**
     * Relógio em UTC com resolução de microssegundos, a mesma precisão do {@code timestamptz} do
     * PostgreSQL. Com nanossegundos, o banco arredonda o valor gravado e comparações como
     * "expirou?" mudam de resultado depois de ler o registro de volta.
     */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }
}
