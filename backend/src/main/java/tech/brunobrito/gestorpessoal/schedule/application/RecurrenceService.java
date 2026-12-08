package tech.brunobrito.gestorpessoal.schedule.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceRule;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.RecurrenceRuleRepository;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/** Recorrências do tenant ativo (docs/architecture.md §10.5, RN-20 a RN-27). */
@Service
public class RecurrenceService {

    static final String ENTITY_TYPE = "RECURRENCE_RULE";
    /** Ativas primeiro; depois pela próxima ocorrência (as sem próxima no fim) e pela descrição. */
    private static final Comparator<RecurrenceRule> LIST_ORDER = Comparator
            .comparing((RecurrenceRule rule) -> !rule.isActive())
            .thenComparing(RecurrenceRule::getNextOccurrence, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(RecurrenceRule::getDescription, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(RecurrenceRule::getId);

    private final RecurrenceRuleRepository rules;
    private final ScheduledEntryRepository entries;
    private final RecurrenceGenerator generator;
    private final EntryReferences references;
    private final EntryViews views;
    private final TenantService tenantService;
    private final AuditLog auditLog;

    public RecurrenceService(RecurrenceRuleRepository rules, ScheduledEntryRepository entries,
                             RecurrenceGenerator generator, EntryReferences references, EntryViews views,
                             TenantService tenantService, AuditLog auditLog) {
        this.rules = rules;
        this.entries = entries;
        this.generator = generator;
        this.references = references;
        this.views = views;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
    }

    @Transactional(readOnly = true)
    public List<RecurrenceResponse> list() {
        return rules.findAll().stream().sorted(LIST_ORDER).map(rule -> RecurrenceResponse.from(rule, null)).toList();
    }

    /** A regra, com os lançamentos que gerou, do vencimento mais distante ao mais antigo. */
    @Transactional(readOnly = true)
    public RecurrenceResponse get(UUID id) {
        RecurrenceRule rule = rules.findById(id).orElseThrow(ScheduleException::recurrenceNotFound);
        return RecurrenceResponse.from(rule,
                views.of(entries.findByRecurrenceRuleIdOrderByDueDateDescIdDesc(id), today()));
    }

    /**
     * Cria a regra e já gera as ocorrências do horizonte (RN-24). A primeira é a primeira a partir de hoje,
     * mesmo com o início no passado (RN-20). Audita a criação (RN-70).
     */
    @Transactional
    public RecurrenceResponse create(UUID userId, RecurrenceCommand command) {
        LocalDate today = today();
        Map<String, String> errors = new LinkedHashMap<>();
        if (command.endDate() != null && command.endDate().isBefore(command.startDate())) {
            errors.put("endDate", "O fim não pode ser antes do início.");
        } else if (command.endDate() != null && command.endDate().isBefore(today)) {
            errors.put("endDate", "O fim não pode estar no passado.");
        }
        references.checkCategory(command.categoryId(), command.direction(), null, errors);
        references.checkAccount(command.accountId(), null, errors);
        if (!errors.isEmpty()) {
            throw ScheduleException.invalid(errors);
        }
        RecurrenceRule rule = RecurrenceRule.create(TenantContextHolder.require(), userId, command.direction(),
                command.description(), scaled(command.amount()), command.categoryId(), command.accountId(),
                command.frequency(), command.intervalCount(), command.startDate(), command.endDate());
        LocalDate from = command.startDate().isAfter(today) ? command.startDate() : today;
        rule.moveNext(rule.schedule().firstOnOrAfter(from).orElse(null));
        rules.save(rule);
        generator.generate(rule, today);
        auditLog.record(ENTITY_TYPE, rule.getId(), "CREATE", null, snapshot(rule));
        return RecurrenceResponse.from(rule, null);
    }

    private LocalDate today() {
        return tenantService.today(TenantContextHolder.require());
    }

    static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Valores da regra para a auditoria (RN-70). */
    static Map<String, Object> snapshot(RecurrenceRule rule) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("direction", rule.getDirection().name());
        values.put("description", rule.getDescription());
        values.put("amount", EntryResponse.money(rule.getAmount()));
        values.put("categoryId", rule.getCategoryId());
        values.put("accountId", rule.getAccountId());
        values.put("frequency", rule.getFrequency().name());
        values.put("intervalCount", rule.getIntervalCount());
        values.put("startDate", rule.getStartDate().toString());
        values.put("endDate", rule.getEndDate() == null ? null : rule.getEndDate().toString());
        values.put("active", rule.isActive());
        return values;
    }
}
