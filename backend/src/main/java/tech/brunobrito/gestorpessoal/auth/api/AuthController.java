package tech.brunobrito.gestorpessoal.auth.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tech.brunobrito.gestorpessoal.auth.application.AuthResult;
import tech.brunobrito.gestorpessoal.auth.application.AuthService;
import tech.brunobrito.gestorpessoal.auth.application.InvalidRefreshTokenException;
import tech.brunobrito.gestorpessoal.auth.application.PasswordResetService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final RefreshCookieFactory cookies;

    public AuthController(AuthService authService, PasswordResetService passwordResetService, RefreshCookieFactory cookies) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        AuthResult result = authService.register(request.name(), request.email(), request.password(),
                request.timezone(), userAgent(http));
        return withSession(HttpStatus.CREATED, result);
    }

    @PostMapping("/login")
    ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        AuthResult result = authService.login(request.email(), request.password(), http.getRemoteAddr(), userAgent(http));
        return withSession(HttpStatus.OK, result);
    }

    /**
     * Em caso de falha o cookie <strong>não</strong> é apagado: numa corrida entre abas, a outra
     * aba acabou de gravar o cookie novo, e apagá-lo derrubaria a sessão válida.
     */
    @PostMapping("/refresh")
    ResponseEntity<AuthResponse> refresh(@CookieValue(name = RefreshCookieFactory.COOKIE_NAME, required = false) String refreshToken,
                                         HttpServletRequest http) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new InvalidRefreshTokenException();
        }
        return withSession(HttpStatus.OK, authService.refresh(refreshToken, userAgent(http)));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = RefreshCookieFactory.COOKIE_NAME, required = false) String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            authService.logout(refreshToken);
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    /** Sempre 202 sem corpo, exista ou não o e-mail. */
    @PostMapping("/password/forgot")
    ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest http) {
        passwordResetService.requestReset(request.email(), http.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/password/reset")
    ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<AuthResponse> withSession(HttpStatus status, AuthResult result) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookies.create(result.refresh()).toString())
                .body(AuthResponse.from(result));
    }

    static String userAgent(HttpServletRequest http) {
        return http.getHeader(HttpHeaders.USER_AGENT);
    }
}
