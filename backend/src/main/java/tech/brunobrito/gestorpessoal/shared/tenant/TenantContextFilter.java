package tech.brunobrito.gestorpessoal.shared.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/**
 * Define o tenant da requisição a partir do header {@code X-Tenant-Id}, depois de conferir o vínculo
 * do usuário (docs/architecture.md §6.2, RN-61). Roda depois da autenticação JWT. Não é um bean:
 * é criado na cadeia de segurança para não ser registrado duas vezes no servlet container.
 */
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String TENANT_HEADER = "X-Tenant-Id";

    private final TenantAccessVerifier accessVerifier;
    private final HandlerExceptionResolver exceptionResolver;

    public TenantContextFilter(TenantAccessVerifier accessVerifier, HandlerExceptionResolver exceptionResolver) {
        this.accessVerifier = accessVerifier;
        this.exceptionResolver = exceptionResolver;
    }

    /** Rotas sem tenant: autenticação e dados do próprio usuário. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !path.startsWith("/api/v1/")
                || path.startsWith("/api/v1/auth/")
                || path.equals("/api/v1/me")
                || path.startsWith("/api/v1/me/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            // sem autenticação, a autorização mais adiante responde 401
            chain.doFilter(request, response);
            return;
        }
        UUID tenantId;
        try {
            tenantId = parseTenantHeader(request.getHeader(TENANT_HEADER));
            UUID userId = UUID.fromString(jwt.getToken().getSubject());
            if (!accessVerifier.hasActiveAccess(userId, tenantId)) {
                throw new TenantAccessDeniedException();
            }
        } catch (ApiException ex) {
            exceptionResolver.resolveException(request, response, null, ex);
            return;
        }
        TenantContextHolder.set(tenantId);
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
        }
    }

    private static UUID parseTenantHeader(String header) {
        if (header == null || header.isBlank()) {
            throw InvalidTenantHeaderException.missing();
        }
        try {
            return UUID.fromString(header.trim());
        } catch (IllegalArgumentException ex) {
            throw InvalidTenantHeaderException.malformed();
        }
    }
}
