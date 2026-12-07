package tech.brunobrito.gestorpessoal.auth.application;

import java.time.Duration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.shared.ratelimit.RateLimitExceededException;
import tech.brunobrito.gestorpessoal.shared.ratelimit.RateLimiter;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;
import tech.brunobrito.gestorpessoal.user.application.UserCredentials;
import tech.brunobrito.gestorpessoal.user.application.UserService;
import tech.brunobrito.gestorpessoal.user.application.UserView;

/** Cadastro e login. Ver docs/architecture.md §6.1 e RN-60, RN-63. */
@Service
public class AuthService {

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final int LOGIN_MAX_PER_IP = 20;
    private static final int LOGIN_MAX_PER_EMAIL = 10;

    private final UserService userService;
    private final TenantService tenantService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final RefreshTokenService refreshTokenService;
    private final RateLimiter rateLimiter;
    /** Hash usado quando o e-mail não existe, para o tempo de resposta não revelar isso. */
    private final String dummyPasswordHash;

    public AuthService(UserService userService, TenantService tenantService, PasswordEncoder passwordEncoder,
                       JwtTokenService jwtTokenService, RefreshTokenService refreshTokenService, RateLimiter rateLimiter) {
        this.userService = userService;
        this.tenantService = tenantService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.refreshTokenService = refreshTokenService;
        this.rateLimiter = rateLimiter;
        this.dummyPasswordHash = passwordEncoder.encode("senha-que-nunca-confere");
    }

    @Transactional
    public AuthResult register(String name, String email, String password, String timezone, String userAgent) {
        PasswordPolicy.validate(password);
        UserView user = userService.createUser(name.trim(), EmailNormalizer.normalize(email), passwordEncoder.encode(password));
        tenantService.createPersonalTenant(user.id(), user.name(), timezone);
        AuthEvents.registered(user.id());
        return issueTokens(user, userAgent);
    }

    @Transactional
    public AuthResult login(String email, String password, String clientIp, String userAgent) {
        String normalizedEmail = EmailNormalizer.normalize(email);
        try {
            rateLimiter.check("login:ip:" + clientIp, LOGIN_MAX_PER_IP, LOGIN_WINDOW);
            rateLimiter.check("login:email:" + normalizedEmail, LOGIN_MAX_PER_EMAIL, LOGIN_WINDOW);
        } catch (RateLimitExceededException ex) {
            AuthEvents.loginRateLimited(normalizedEmail, clientIp);
            throw ex;
        }

        UserCredentials credentials = userService.findCredentialsByEmail(normalizedEmail).orElse(null);
        String hashToCheck = credentials == null ? dummyPasswordHash : credentials.passwordHash();
        boolean passwordMatches = passwordEncoder.matches(password, hashToCheck);
        if (credentials == null || !passwordMatches || !credentials.active()) {
            String reason = credentials == null ? "unknown_email" : !passwordMatches ? "wrong_password" : "blocked";
            AuthEvents.loginFailed(reason, normalizedEmail, clientIp);
            throw new InvalidCredentialsException();
        }
        userService.recordLogin(credentials.id());
        AuthEvents.loginSucceeded(credentials.id(), clientIp);
        return issueTokens(new UserView(credentials.id(), credentials.name(), credentials.email()), userAgent);
    }

    /**
     * Troca o refresh token por uma sessão nova. Se o usuário foi bloqueado, revoga todas as
     * sessões dele. A revogação precisa ser gravada mesmo com a exceção, por isso {@code noRollbackFor}.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResult refresh(String rawRefreshToken, String userAgent) {
        RotationResult rotation = refreshTokenService.rotate(rawRefreshToken, userAgent);
        UserView user = userService.findActiveUser(rotation.userId()).orElse(null);
        if (user == null) {
            refreshTokenService.revokeAllForUser(rotation.userId());
            throw new InvalidRefreshTokenException();
        }
        return new AuthResult(user, jwtTokenService.issue(user.id()), rotation.next());
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    private AuthResult issueTokens(UserView user, String userAgent) {
        return new AuthResult(user, jwtTokenService.issue(user.id()), refreshTokenService.issueNew(user.id(), userAgent));
    }
}
