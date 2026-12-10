package tech.brunobrito.gestorpessoal.shared.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Limite de tentativas em memória, por instância, com janela fixa por chave.
 * Ver docs/architecture.md §6.1.
 */
@Component
public class RateLimiter {

    private static final int PRUNE_THRESHOLD = 10_000;

    private record Window(Instant resetsAt, int count) {
    }

    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Conta uma tentativa para {@code key}; lança {@link RateLimitExceededException} acima de {@code maxAttempts}. */
    public void check(String key, int maxAttempts, Duration window) {
        Instant now = clock.instant();
        if (windows.size() > PRUNE_THRESHOLD) {
            windows.values().removeIf(w -> !now.isBefore(w.resetsAt()));
        }
        Window current = windows.compute(key, (k, existing) ->
                existing == null || !now.isBefore(existing.resetsAt())
                        ? new Window(now.plus(window), 1)
                        : new Window(existing.resetsAt(), existing.count() + 1));
        if (current.count() > maxAttempts) {
            throw new RateLimitExceededException(Duration.between(now, current.resetsAt()));
        }
    }
}
