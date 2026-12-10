package tech.brunobrito.gestorpessoal.shared.ratelimit;

import java.time.Duration;
import org.springframework.http.HttpStatus;
import tech.brunobrito.gestorpessoal.shared.web.ApiException;

/** 429 com o tempo de espera, que vira o header {@code Retry-After}. */
public class RateLimitExceededException extends ApiException {

    private final Duration retryAfter;

    public RateLimitExceededException(Duration retryAfter) {
        super(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas", "Muitas tentativas. Tente novamente em alguns minutos.");
        this.retryAfter = retryAfter;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
