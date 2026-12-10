package tech.brunobrito.gestorpessoal.notification.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import tech.brunobrito.gestorpessoal.notification.application.LogNotificationMailer;
import tech.brunobrito.gestorpessoal.notification.application.NotificationMailer;
import tech.brunobrito.gestorpessoal.notification.application.SmtpNotificationMailer;

/** SMTP quando {@code spring.mail.host} estiver preenchido; senão, o resumo vai para o log (RN-136). */
@Configuration(proxyBeanMethods = false)
public class NotificationMailerConfig {

    @Bean
    @ConditionalOnExpression("!'${spring.mail.host:}'.isBlank()")
    NotificationMailer smtpNotificationMailer(JavaMailSender mailSender,
                                              @Value("${app.mail.from:nao-responda@gestorpessoal.app}") String from) {
        return new SmtpNotificationMailer(mailSender, from);
    }

    @Bean
    @ConditionalOnMissingBean(NotificationMailer.class)
    NotificationMailer logNotificationMailer() {
        return new LogNotificationMailer();
    }
}
