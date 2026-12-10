package tech.brunobrito.gestorpessoal.schedule.application;

import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceRule;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceSchedule;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.RecurrenceOccurrences;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.RecurrenceRuleRepository;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/**
 * Gera os lançamentos previstos das recorrências até hoje + horizonte, no fuso do espaço (RN-20 a RN-24). Os
 * lançamentos gerados têm como autor quem criou a regra e não são auditados um a um (§12 item 67).
 */
@Service
public class RecurrenceGenerator {

    private final RecurrenceRuleRepository rules;
    private final RecurrenceOccurrences occurrences;
    private final TenantService tenantService;
    private final int horizonDays;

    public RecurrenceGenerator(RecurrenceRuleRepository rules, RecurrenceOccurrences occurrences,
                               TenantService tenantService,
                               @Value("${app.recurrences.horizon-days:60}") int horizonDays) {
        this.rules = rules;
        this.occurrences = occurrences;
        this.tenantService = tenantService;
        this.horizonDays = horizonDays;
    }

    /**
     * Gera as ocorrências da regra, a partir de {@code next_occurrence}, até o horizonte, e avança
     * {@code next_occurrence} (RN-23). Quem chama já travou a regra. Devolve quantos lançamentos entraram.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int generate(RecurrenceRule lockedRule, LocalDate today) {
        if (!lockedRule.isActive()) {
            return 0;
        }
        rules.flush();
        LocalDate horizon = today.plusDays(horizonDays);
        RecurrenceSchedule schedule = lockedRule.schedule();
        LocalDate next = lockedRule.getNextOccurrence();
        int inserted = 0;
        while (next != null && !next.isAfter(horizon)) {
            if (occurrences.insert(lockedRule, next)) {
                inserted++;
            }
            next = schedule.after(next).orElse(null);
        }
        lockedRule.moveNext(next);
        return inserted;
    }

    /** O job: todas as regras ativas do tenant do contexto com ocorrência dentro do horizonte (RN-24). */
    @Transactional
    public int generateDueForCurrentTenant() {
        LocalDate today = tenantService.today(TenantContextHolder.require());
        int inserted = 0;
        for (RecurrenceRule rule : rules.findDueForUpdate(today.plusDays(horizonDays))) {
            inserted += generate(rule, today);
        }
        return inserted;
    }
}
