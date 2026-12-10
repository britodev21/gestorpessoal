package tech.brunobrito.gestorpessoal.auth.application;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.util.UriComponentsBuilder;
import tech.brunobrito.gestorpessoal.auth.config.AuthProperties;
import tech.brunobrito.gestorpessoal.auth.domain.PasswordResetToken;
import tech.brunobrito.gestorpessoal.auth.infrastructure.PasswordResetTokenRepository;
import tech.brunobrito.gestorpessoal.shared.ratelimit.RateLimitExceededException;
import tech.brunobrito.gestorpessoal.shared.ratelimit.RateLimiter;
import tech.brunobrito.gestorpessoal.user.application.UserCredentials;
import tech.brunobrito.gestorpessoal.user.application.UserService;

/** Recuperação de senha por link de uso único, válido por 1 hora (docs/architecture.md §6.1). */
@Service
public class PasswordResetService {

    private static final Duration FORGOT_WINDOW = Duration.ofHours(1);
    private static final int FORGOT_MAX_PER_IP = 10;
    private static final int FORGOT_MAX_PER_EMAIL = 3;
    private static final String RESET_PAGE = "/redefinir-senha";

    private final PasswordResetTokenRepository repository;
    private final UserService userService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetNotifier notifier;
    private final RateLimiter rateLimiter;
    private final AuthProperties properties;
    private final Clock clock;

    public PasswordResetService(PasswordResetTokenRepository repository, UserService userService,
                                RefreshTokenService refreshTokenService, PasswordEncoder passwordEncoder,
                                PasswordResetNotifier notifier, RateLimiter rateLimiter, AuthProperties properties,
                                Clock clock) {
        this.repository = repository;
        this.userService = userService;
        this.refreshTokenService = refreshTokenService;
        this.passwordEncoder = passwordEncoder;
        this.notifier = notifier;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Sempre termina igual para o cliente, exista ou não o e-mail. O excesso por IP gera 429; o
     * excesso por e-mail é ignorado em silêncio, para não revelar que o e-mail existe.
     */
    @Transactional
    public void requestReset(String email, String clientIp) {
        String normalizedEmail = EmailNormalizer.normalize(email);
        rateLimiter.check("forgot:ip:" + clientIp, FORGOT_MAX_PER_IP, FORGOT_WINDOW);
        try {
            rateLimiter.check("forgot:email:" + normalizedEmail, FORGOT_MAX_PER_EMAIL, FORGOT_WINDOW);
        } catch (RateLimitExceededException silent) {
            AuthEvents.passwordResetRequested("rate_limited", normalizedEmail, clientIp);
            return;
        }
        UserCredentials user = userService.findCredentialsByEmail(normalizedEmail)
                .filter(UserCredentials::active)
                .orElse(null);
        AuthEvents.passwordResetRequested(user == null ? "no_active_account" : "link_sent", normalizedEmail, clientIp);
        if (user != null) {
            issueAndNotify(user);
        }
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        Instant now = clock.instant();
        PasswordResetToken token = repository.findByTokenHashForUpdate(TokenHashing.sha256Hex(rawToken))
                .filter(candidate -> candidate.isUsableAt(now))
                .orElseThrow(InvalidPasswordResetTokenException::new);
        PasswordPolicy.validate(newPassword);
        userService.updatePasswordHash(token.getUserId(), passwordEncoder.encode(newPassword));
        token.markUsed(now);
        refreshTokenService.revokeAllForUser(token.getUserId());
        AuthEvents.passwordResetCompleted(token.getUserId());
    }

    private void issueAndNotify(UserCredentials user) {
        String rawToken = TokenHashing.newOpaqueToken();
        repository.save(PasswordResetToken.issue(user.id(), TokenHashing.sha256Hex(rawToken),
                clock.instant().plus(properties.passwordResetTtl())));
        URI link = UriComponentsBuilder.fromUriString(properties.frontendBaseUrl())
                .path(RESET_PAGE)
                .queryParam("token", rawToken)
                .build()
                .toUri();
        // Só envia depois do commit: o link nunca chega antes de o token existir no banco.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                notifier.sendResetLink(user.email(), user.name(), link);
            }
        });
    }
}
