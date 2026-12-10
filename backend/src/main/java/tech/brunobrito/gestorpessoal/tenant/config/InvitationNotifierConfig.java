package tech.brunobrito.gestorpessoal.tenant.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import tech.brunobrito.gestorpessoal.tenant.application.InvitationNotifier;
import tech.brunobrito.gestorpessoal.tenant.application.LogInvitationNotifier;
import tech.brunobrito.gestorpessoal.tenant.application.SmtpInvitationNotifier;

/** SMTP quando {@code spring.mail.host} estiver preenchido; senão, o link vai para o log (RN-125). */
@Configuration(proxyBeanMethods = false)
public class InvitationNotifierConfig {

    @Bean
    @ConditionalOnExpression("!'${spring.mail.host:}'.isBlank()")
    InvitationNotifier smtpInvitationNotifier(JavaMailSender mailSender,
                                              @Value("${app.mail.from:nao-responda@gestorpessoal.app}") String from) {
        return new SmtpInvitationNotifier(mailSender, from);
    }

    @Bean
    @ConditionalOnMissingBean(InvitationNotifier.class)
    InvitationNotifier logInvitationNotifier() {
        return new LogInvitationNotifier();
    }
}
