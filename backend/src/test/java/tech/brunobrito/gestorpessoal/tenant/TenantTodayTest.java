package tech.brunobrito.gestorpessoal.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tech.brunobrito.gestorpessoal.support.IntegrationTest;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/** "Hoje" é sempre a data no fuso do tenant (RN-80). */
class TenantTodayTest extends IntegrationTest {

    @Autowired
    TenantService tenantService;

    @Test
    void todayUsesTenantTimezone() {
        UUID tenant = newTenant(); // fuso padrão: America/Campo_Grande (UTC-4)

        clock.set(Instant.parse("2026-12-07T03:30:00Z"));
        assertThat(tenantService.today(tenant)).isEqualTo(LocalDate.of(2026, 12, 6));

        clock.set(Instant.parse("2026-12-07T04:30:00Z"));
        assertThat(tenantService.today(tenant)).isEqualTo(LocalDate.of(2026, 12, 7));
    }
}
