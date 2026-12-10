package tech.brunobrito.gestorpessoal.shared.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import tech.brunobrito.gestorpessoal.support.MutableClock;

class RateLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final MutableClock clock = new MutableClock();
    private final RateLimiter limiter = new RateLimiter(clock);

    @Test
    void allowsUpToMaxAttemptsThenRejectsWithRetryAfter() {
        for (int i = 0; i < 3; i++) {
            limiter.check("k", 3, WINDOW);
        }

        assertThatThrownBy(() -> limiter.check("k", 3, WINDOW))
                .isInstanceOfSatisfying(RateLimitExceededException.class, ex ->
                        assertThat(ex.retryAfter()).isPositive().isLessThanOrEqualTo(WINDOW));
    }

    @Test
    void allowsAgainAfterTheWindow() {
        for (int i = 0; i < 3; i++) {
            limiter.check("k", 3, WINDOW);
        }
        assertThatThrownBy(() -> limiter.check("k", 3, WINDOW)).isInstanceOf(RateLimitExceededException.class);

        clock.advance(WINDOW);

        assertThatCode(() -> limiter.check("k", 3, WINDOW)).doesNotThrowAnyException();
    }

    @Test
    void keysAreIndependent() {
        for (int i = 0; i < 3; i++) {
            limiter.check("a", 3, WINDOW);
        }

        assertThatCode(() -> limiter.check("b", 3, WINDOW)).doesNotThrowAnyException();
    }
}
