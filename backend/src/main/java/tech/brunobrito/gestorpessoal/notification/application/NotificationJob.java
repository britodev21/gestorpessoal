package tech.brunobrito.gestorpessoal.notification.application;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/**
 * Job diário dos avisos, às 08:00 de Campo Grande (docs/architecture.md §10.15). Cada espaço ativo roda na própria
 * transação, com o tenant no contexto antes de ela abrir (RLS); a falha de um vai para o log e não para os outros.
 */
@Component
public class NotificationJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationJob.class);

    private final TenantService tenantService;
    private final NotificationGenerator generator;

    public NotificationJob(TenantService tenantService, NotificationGenerator generator) {
        this.tenantService = tenantService;
        this.generator = generator;
    }

    @Scheduled(cron = "${app.notifications.cron:0 0 8 * * *}", zone = "America/Campo_Grande")
    public void run() {
        int created = 0;
        int failed = 0;
        for (UUID tenantId : tenantService.activeTenantIds()) {
            try {
                created += TenantContextHolder.callInTenant(tenantId, generator::generateForCurrentTenant);
            } catch (RuntimeException ex) {
                failed++;
                log.error("Falha ao gerar os avisos do espaço {}", tenantId, ex);
            }
        }
        log.info("Avisos: {} gerados; {} espaços com falha", created, failed);
    }
}
