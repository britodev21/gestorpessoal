package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;
import tech.brunobrito.gestorpessoal.account.infrastructure.FinancialAccountRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;
import tech.brunobrito.gestorpessoal.tenant.application.TenantService;

/** Interface pública do módulo de contas. Todas as operações valem para o tenant ativo (RLS). */
@Service
public class AccountService {

    static final String ENTITY_TYPE = "FINANCIAL_ACCOUNT";

    private final FinancialAccountRepository repository;
    private final TenantService tenantService;
    private final AuditLog auditLog;
    private final AccountMovements movements;

    public AccountService(FinancialAccountRepository repository, TenantService tenantService, AuditLog auditLog,
                          AccountMovements movements) {
        this.repository = repository;
        this.tenantService = tenantService;
        this.auditLog = auditLog;
        this.movements = movements;
    }

    /** Todas as contas (ativas e arquivadas), por nome, com o saldo atual (uma consulta só para os saldos). */
    @Transactional(readOnly = true)
    public List<AccountResponse> listAccounts() {
        List<FinancialAccount> accounts = repository.findAllOrderedByName();
        Map<UUID, LocalDate> since = new LinkedHashMap<>();
        accounts.forEach(account -> since.put(account.getId(), account.getInitialBalanceDate()));
        Map<UUID, BigDecimal> effects = movements.netEffects(since);
        return accounts.stream().map(account -> AccountResponse.from(account, balance(account, effects))).toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID id) {
        return toResponse(find(id));
    }

    @Transactional
    public AccountResponse createAccount(AccountCommand command) {
        UUID tenantId = TenantContextHolder.require();
        LocalDate date = resolveInitialBalanceDate(tenantId, command.initialBalanceDate());
        if (repository.existsByNameIgnoreCase(command.name())) {
            throw AccountException.duplicateName();
        }
        FinancialAccount account = FinancialAccount.create(tenantId, command.name(), command.type(),
                scaled(command.initialBalance()), date);
        repository.save(account);
        flushOrDuplicateName();
        return toResponse(account);
    }

    /** Substitui os dados da conta. Mudar o saldo inicial ou a data dele é auditado (RN-03, RN-70). */
    @Transactional
    public AccountResponse updateAccount(UUID id, AccountCommand command) {
        FinancialAccount account = findForUpdate(id);
        if (!account.isActive()) {
            throw AccountException.archived();
        }
        LocalDate date = resolveInitialBalanceDate(account.getTenantId(), command.initialBalanceDate());
        if (repository.existsByNameIgnoreCaseAndIdNot(command.name(), id)) {
            throw AccountException.duplicateName();
        }
        BigDecimal initialBalance = scaled(command.initialBalance());
        boolean balanceChanged = account.getInitialBalance().compareTo(initialBalance) != 0
                || !account.getInitialBalanceDate().equals(date);
        Map<String, Object> before = initialBalanceSnapshot(account);
        account.update(command.name(), command.type(), initialBalance, date);
        flushOrDuplicateName();
        if (balanceChanged) {
            auditLog.record(ENTITY_TYPE, id, "UPDATE_INITIAL_BALANCE", before, initialBalanceSnapshot(account));
        }
        return toResponse(account);
    }

    /** Arquiva a conta; só com saldo atual zero (RN-01). Arquivar uma conta já arquivada não muda nada. */
    @Transactional
    public AccountResponse archiveAccount(UUID id) {
        FinancialAccount account = findForUpdate(id);
        if (account.isActive()) {
            if (currentBalance(account).signum() != 0) {
                throw AccountException.nonZeroBalance();
            }
            account.archive();
            auditLog.record(ENTITY_TYPE, id, "ARCHIVE", Map.of("active", true), Map.of("active", false));
        }
        return toResponse(account);
    }

    @Transactional
    public AccountResponse reactivateAccount(UUID id) {
        FinancialAccount account = findForUpdate(id);
        if (!account.isActive()) {
            account.reactivate();
            auditLog.record(ENTITY_TYPE, id, "REACTIVATE", Map.of("active", false), Map.of("active", true));
        }
        return toResponse(account);
    }

    /** Exclui a conta enquanto nada a referencia; as FKs recusam o resto (RN-01). */
    @Transactional
    public void deleteAccount(UUID id) {
        FinancialAccount account = findForUpdate(id);
        Map<String, Object> snapshot = snapshot(account);
        repository.delete(account);
        try {
            repository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw AccountException.inUse();
        }
        auditLog.record(ENTITY_TYPE, id, "DELETE", snapshot, null);
    }

    /**
     * Trava a conta para lançar nela (movimentações) e diz se existe no tenant e se está ativa. A trava
     * dura até o fim da transação de quem chama: arquivar a conta espera o lançamento, e o lançamento
     * espera um arquivamento em andamento, então a conta nunca fica arquivada com saldo (RN-01).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<AccountSummary> lockForMovement(UUID id) {
        return repository.findByIdForShare(id).map(account -> new AccountSummary(account.getId(), account.isActive()));
    }

    /**
     * Saldo atual (RN-03): saldo inicial + efeito das movimentações não canceladas com data igual ou
     * posterior à data do saldo inicial. Nunca é gravado.
     */
    BigDecimal currentBalance(FinancialAccount account) {
        return balance(account, movements.netEffects(Map.of(account.getId(), account.getInitialBalanceDate())));
    }

    private static BigDecimal balance(FinancialAccount account, Map<UUID, BigDecimal> effects) {
        return account.getInitialBalance().add(effects.getOrDefault(account.getId(), BigDecimal.ZERO));
    }

    private FinancialAccount find(UUID id) {
        return repository.findById(id).orElseThrow(AccountException::notFound);
    }

    /** Para alterar: trava a linha, para que cliques duplos e abas paralelas decidam um de cada vez. */
    private FinancialAccount findForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(AccountException::notFound);
    }

    private LocalDate resolveInitialBalanceDate(UUID tenantId, LocalDate requested) {
        LocalDate today = tenantService.today(tenantId);
        if (requested == null) {
            return today;
        }
        if (requested.isAfter(today)) {
            throw AccountException.futureInitialBalanceDate();
        }
        return requested;
    }

    /** Grava agora para que o índice único de nome responda dentro deste método (corrida entre requisições). */
    private void flushOrDuplicateName() {
        try {
            repository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw AccountException.duplicateName();
        }
    }

    private AccountResponse toResponse(FinancialAccount account) {
        return AccountResponse.from(account, currentBalance(account));
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static Map<String, Object> initialBalanceSnapshot(FinancialAccount account) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("initialBalance", AccountResponse.money(account.getInitialBalance()));
        values.put("initialBalanceDate", account.getInitialBalanceDate().toString());
        return values;
    }

    private static Map<String, Object> snapshot(FinancialAccount account) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", account.getName());
        values.put("type", account.getType().name());
        values.putAll(initialBalanceSnapshot(account));
        values.put("active", account.isActive());
        return values;
    }
}
