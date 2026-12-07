package tech.brunobrito.gestorpessoal.auth.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.auth.config.AuthProperties;
import tech.brunobrito.gestorpessoal.auth.domain.RefreshToken;
import tech.brunobrito.gestorpessoal.auth.infrastructure.RefreshTokenRepository;

/**
 * Refresh tokens com rotação a cada uso e detecção de reuso. Ver docs/architecture.md §6.1.
 */
@Service
public class RefreshTokenService {

    private static final int USER_AGENT_MAX = 255;

    private final RefreshTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;

    public RefreshTokenService(RefreshTokenRepository repository, AuthProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public IssuedRefreshToken issueNew(UUID userId, String userAgent) {
        return issueInFamily(userId, UUID.randomUUID(), userAgent);
    }

    /**
     * Troca o token por um novo da mesma família. Reuso de um token já rotacionado dentro da janela
     * de tolerância (corrida entre abas) só é recusado; fora dela, revoga a família inteira. A
     * revogação precisa ser gravada mesmo com a exceção, por isso {@code noRollbackFor}.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public RotationResult rotate(String rawToken, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        RefreshToken current = repository.findByTokenHashForUpdate(TokenHashing.sha256Hex(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        Instant now = clock.instant();

        if (current.isRevoked()) {
            boolean raceBetweenTabs = current.getReplacedById() != null
                    && current.getRevokedAt().isAfter(now.minus(properties.refreshReuseGrace()));
            if (!raceBetweenTabs) {
                repository.findByFamilyIdAndRevokedAtIsNull(current.getFamilyId()).forEach(token -> token.revoke(now));
                AuthEvents.refreshTokenReuseDetected(current.getUserId(), current.getFamilyId());
            }
            throw new InvalidRefreshTokenException();
        }
        if (current.isExpiredAt(now)) {
            throw new InvalidRefreshTokenException();
        }

        IssuedRefreshToken next = issueInFamily(current.getUserId(), current.getFamilyId(), userAgent);
        current.rotateTo(next.id(), now);
        return new RotationResult(current.getUserId(), next);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        repository.findByTokenHashForUpdate(TokenHashing.sha256Hex(rawToken)).ifPresent(token -> token.revoke(now));
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        Instant now = clock.instant();
        repository.findByUserIdAndRevokedAtIsNull(userId).forEach(token -> token.revoke(now));
    }

    private IssuedRefreshToken issueInFamily(UUID userId, UUID familyId, String userAgent) {
        String rawToken = TokenHashing.newOpaqueToken();
        Instant expiresAt = clock.instant().plus(properties.refreshTokenTtl());
        RefreshToken saved = repository.save(RefreshToken.issue(
                userId, TokenHashing.sha256Hex(rawToken), familyId, expiresAt, truncate(userAgent)));
        return new IssuedRefreshToken(saved.getId(), rawToken, expiresAt);
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return null;
        }
        return userAgent.length() <= USER_AGENT_MAX ? userAgent : userAgent.substring(0, USER_AGENT_MAX);
    }
}
