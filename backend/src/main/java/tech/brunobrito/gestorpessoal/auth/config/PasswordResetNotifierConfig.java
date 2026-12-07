package tech.brunobrito.gestorpessoal.auth.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;
import tech.brunobrito.gestorpessoal.auth.application.LogPasswordResetNotifier;
import tech.brunobrito.gestorpessoal.auth.application.PasswordResetNotifier;
import tech.brunobrito.gestorpessoal.auth.application.SmtpPasswordResetNotifier;

/** SMTP quando {@code spring.mail.host} estiver definido; senão, o link vai para o log (desenvolvimento). */
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class PasswordResetNotifierConfig {

    @Bean
    @ConditionalOnProperty("spring.mail.host")
    PasswordResetNotifier smtpPasswordResetNotifier(JavaMailSender mailSender,
                                                    @Value("${app.mail.from:nao-responda@gestorpessoal.app}") String from) {
        return new SmtpPasswordResetNotifier(mailSender, from);
    }

    @Bean
    @ConditionalOnMissingBean(PasswordResetNotifier.class)
    PasswordResetNotifier logPasswordResetNotifier() {
        return new LogPasswordResetNotifier();
    }
}
