package tech.brunobrito.gestorpessoal.shared.tenant;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Tenant ativo da thread atual.
 *
 * <p>O tenant precisa estar definido <strong>antes</strong> de a transação começar: é no início
 * da transação que {@link TenantAwareJpaTransactionManager} aplica o contexto no banco. Dentro de
 * uma transação já aberta (por exemplo, no cadastro, que cria o tenant), use
 * {@link TenantDatabaseContext#applyToCurrentTransaction(UUID)}.
 */
public final class TenantContextHolder {

    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();

    private TenantContextHolder() {
    }

    public static Optional<UUID> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    /** Tenant ativo; lança {@link IllegalStateException} se nenhum estiver definido. */
    public static UUID require() {
        return current().orElseThrow(() -> new IllegalStateException("Nenhum tenant no contexto"));
    }

    public static void set(UUID tenantId) {
        CURRENT.set(Objects.requireNonNull(tenantId, "tenantId"));
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** Executa {@code work} com o tenant definido e restaura o valor anterior ao final. */
    public static <T> T callInTenant(UUID tenantId, Supplier<T> work) {
        UUID previous = CURRENT.get();
        set(tenantId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static void runInTenant(UUID tenantId, Runnable work) {
        callInTenant(tenantId, () -> {
            work.run();
            return null;
        });
    }
}
