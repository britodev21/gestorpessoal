package tech.brunobrito.gestorpessoal.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;

class RefreshTokenServiceTest extends IntegrationTest {

    @Autowired
    RefreshTokenService service;

    UUID userId;

    @BeforeEach
    void createUser() {
        userId = newUser();
    }

    @Test
    void rotateIssuesNewTokenInSameFamilyAndRevokesOld() {
        IssuedRefreshToken first = service.issueNew(userId, "JUnit");

        RotationResult result = service.rotate(first.rawToken(), "JUnit");

        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.next().rawToken()).isNotEqualTo(first.rawToken());
        var old = jdbc.queryForMap("select revoked_at, replaced_by_id, family_id from refresh_tokens where id = ?", first.id());
        assertThat(old.get("revoked_at")).isNotNull();
        assertThat(old.get("replaced_by_id")).isEqualTo(result.next().id());
        UUID nextFamily = jdbc.queryForObject("select family_id from refresh_tokens where id = ?", UUID.class, result.next().id());
        assertThat(nextFamily).isEqualTo(old.get("family_id"));
    }

    @Test
    void reusingRotatedTokenWithinGraceDoesNotRevokeFamily() {
        IssuedRefreshToken first = service.issueNew(userId, null);
        IssuedRefreshToken second = service.rotate(first.rawToken(), null).next();
        clock.advance(Duration.ofSeconds(10));

        assertThatThrownBy(() -> service.rotate(first.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThat(service.rotate(second.rawToken(), null).userId()).isEqualTo(userId);
    }

    @Test
    void reusingRotatedTokenAfterGraceRevokesWholeFamily() {
        IssuedRefreshToken first = service.issueNew(userId, null);
        IssuedRefreshToken second = service.rotate(first.rawToken(), null).next();
        clock.advance(Duration.ofSeconds(31));

        assertThatThrownBy(() -> service.rotate(first.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate(second.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        IssuedRefreshToken token = service.issueNew(userId, null);
        clock.advance(Duration.ofDays(30));

        assertThatThrownBy(() -> service.rotate(token.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void unknownTokenIsRejected() {
        assertThatThrownBy(() -> service.rotate("token-que-nao-existe", null)).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void storedValueIsHashNotRawToken() {
        IssuedRefreshToken token = service.issueNew(userId, null);

        String stored = jdbc.queryForObject("select token_hash from refresh_tokens where id = ?", String.class, token.id());

        assertThat(stored).isEqualTo(TokenHashing.sha256Hex(token.rawToken())).isNotEqualTo(token.rawToken()).hasSize(64);
    }

    @Test
    void revokeAllForUserInvalidatesEveryActiveToken() {
        IssuedRefreshToken a = service.issueNew(userId, null);
        IssuedRefreshToken b = service.issueNew(userId, null);

        service.revokeAllForUser(userId);

        assertThatThrownBy(() -> service.rotate(a.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate(b.rawToken(), null)).isInstanceOf(InvalidRefreshTokenException.class);
    }
}
