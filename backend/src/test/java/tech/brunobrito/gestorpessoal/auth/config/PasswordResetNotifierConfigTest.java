package tech.brunobrito.gestorpessoal.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import tech.brunobrito.gestorpessoal.auth.application.LogPasswordResetNotifier;
import tech.brunobrito.gestorpessoal.auth.application.PasswordResetNotifier;
import tech.brunobrito.gestorpessoal.auth.application.SmtpPasswordResetNotifier;

/**
 * O link de redefinição vai por SMTP só com um servidor de e-mail de verdade. O Compose da VPS repassa
 * {@code SPRING_MAIL_HOST} vazio quando não há e-mail configurado: vazio é o mesmo que não ter.
 */
class PasswordResetNotifierConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PasswordResetNotifierConfig.class)
            .withBean(JavaMailSender.class, JavaMailSenderImpl::new);

    /** O {@code @Async} embrulha o notificador num proxy: compara a classe de verdade. */
    private static Class<?> notifierOf(AssertableApplicationContext context) {
        return AopUtils.getTargetClass(context.getBean(PasswordResetNotifier.class));
    }

    @Test
    void sendsByEmailWhenThereIsAMailServer() {
        runner.withPropertyValues("spring.mail.host=smtp.hostinger.com")
                .run(context -> assertThat(notifierOf(context)).isEqualTo(SmtpPasswordResetNotifier.class));
    }

    @Test
    void logsTheLinkWithoutAMailServer() {
        runner.run(context -> assertThat(notifierOf(context)).isEqualTo(LogPasswordResetNotifier.class));
    }

    @Test
    void anEmptyMailHostMeansNoMailServer() {
        runner.withPropertyValues("spring.mail.host=")
                .run(context -> assertThat(notifierOf(context)).isEqualTo(LogPasswordResetNotifier.class));
    }
}
