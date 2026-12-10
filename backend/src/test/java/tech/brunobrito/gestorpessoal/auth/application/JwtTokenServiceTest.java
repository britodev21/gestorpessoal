package tech.brunobrito.gestorpessoal.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class JwtTokenServiceTest extends IntegrationTest {

    @Autowired
    JwtTokenService jwtTokenService;

    @Autowired
    JwtDecoder jwtDecoder;

    @Test
    void issuedTokenDecodesWithSubjectAndFifteenMinuteExpiry() {
        UUID userId = UUID.randomUUID();

        IssuedAccessToken token = jwtTokenService.issue(userId);
        Jwt decoded = jwtDecoder.decode(token.token());

        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString("iss")).isEqualTo("gestorpessoal");
        assertThat(Duration.between(decoded.getIssuedAt(), decoded.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
        assertThat(token.expiresInSeconds()).isEqualTo(900);
    }
}
