package tech.brunobrito.gestorpessoal.shared.config;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantAwareJpaTransactionManager;

@Configuration(proxyBeanMethods = false)
public class PersistenceConfig {

    /** Substitui o gerenciador padrão do Boot para aplicar o tenant em toda transação. */
    @Bean
    PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
        return new TenantAwareJpaTransactionManager(entityManagerFactory);
    }
}
