package tech.brunobrito.gestorpessoal.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

/**
 * O healthcheck do contêiner usa /actuator/health (docs/architecture.md §10.10). O servidor de e-mail fora do ar
 * (ou o MAIL_HOST vazio que o Compose repassa) não pode deixar o backend "doente": o app funciona sem e-mail.
 */
@TestPropertySource(properties = "spring.mail.host=smtp.invalid")
class MailHealthTest extends IntegrationTest {

    @Test
    void anUnreachableMailServerDoesNotMakeTheBackendUnhealthy() {
        assertThat(mvc.get().uri("/actuator/health")).hasStatus(HttpStatus.OK)
                .bodyJson().extractingPath("$.status").isEqualTo("UP");
    }
}
