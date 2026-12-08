package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/**
 * Job diário das recorrências, às 03:00 de Campo Grande (RN-24). Cada espaço ativo roda na própria transação,
 * com o tenant no contexto antes de ela abrir (RLS); a falha de um vai para o log e não para os outros.
 */
@Component
public class RecurrenceJob {

    private static final Logger log = LoggerFactory.getLogger(RecurrenceJob.class);

    private final TenantService tenantService;
    private final RecurrenceGenerator generator;

    public RecurrenceJob(TenantService tenantService, RecurrenceGenerator generator) {
        this.tenantService = tenantService;
        this.generator = generator;
    }

    @Scheduled(cron = "${app.recurrences.cron:0 0 3 * * *}", zone = "America/Campo_Grande")
    public void run() {
        int inserted = 0;
        int failed = 0;
        for (UUID tenantId : tenantService.activeTenantIds()) {
            try {
                inserted += TenantContextHolder.callInTenant(tenantId, generator::generateDueForCurrentTenant);
            } catch (RuntimeException ex) {
                failed++;
                log.error("Falha ao gerar as recorrências do espaço {}", tenantId, ex);
            }
        }
        log.info("Recorrências: {} lançamentos gerados; {} espaços com falha", inserted, failed);
    }
}
