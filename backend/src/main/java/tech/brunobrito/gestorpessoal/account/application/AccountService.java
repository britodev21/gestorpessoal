package tech.brunobrito.gestorpessoal.account.application;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.account.domain.AccountType;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;
import tech.brunobrito.gestorpessoal.account.infrastructure.FinancialAccountRepository;
import tech.brunobrito.gestorpessoal.shared.audit.AuditLog;
import tech.brunobrito.gestorpessoal.shared.tenant.TenantContextHolder;

/** Interface pública do módulo de contas. Todas as operações valem para o tenant ativo (RLS). */
@Service
public class AccountService {

    static final String ENTITY_TYPE = "FINANCIAL_ACCOUNT";

    private final FinancialAccountRepository repository;
    private final AuditLog auditLog;
    private final AccountMovements movements;

    public AccountService(FinancialAccountRepository repository, AuditLog auditLog, AccountMovements movements) {
        this.repository = repository;
        this.auditLog = auditLog;
        this.movements = movements;
    }

    /**
     * Todas as contas (ativas e arquivadas), por nome, com o saldo atual e o saldo inicial (uma consulta só
     * para todas).
     */
    @Transactional(readOnly = true)
    public List<AccountResponse> listAccounts() {
        List<FinancialAccount> accounts = repository.findAllOrderedByName();
        Map<UUID, AccountPosition> positions =
                movements.positions(accounts.stream().map(FinancialAccount::getId).toList());
        return accounts.stream()
                .map(account -> AccountResponse.from(account,
                        positions.getOrDefault(account.getId(), AccountPosition.NONE)))
                .toList();
    }

    /** Saldo das contas ativas que não são cartão: a dívida do cartão aparece pelas faturas (§12 item 26, RN-42). */
    @Transactional(readOnly = true)
    public BigDecimal activeBalance() {
        List<UUID> ids = repository.findAllOrderedByName().stream()
                .filter(account -> account.isActive() && account.getType() != AccountType.CREDIT_CARD)
                .map(FinancialAccount::getId)
                .toList();
        return movements.positions(ids).values().stream()
                .map(AccountPosition::balance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID id) {
        return toResponse(find(id));
    }

    /** Cria a conta; a de cartão só nasce com o cartão ("Novo cartão", RN-90). */
    @Transactional
    public AccountResponse createAccount(AccountCommand command) {
        UUID tenantId = TenantContextHolder.require();
        if (command.type() == AccountType.CREDIT_CARD) {
            throw AccountException.invalid(Map.of("type", "Para cadastrar um cartão, use \"Novo cartão\"."));
        }
        if (repository.existsByNameIgnoreCase(command.name())) {
            throw AccountException.duplicateName();
        }
        FinancialAccount account = FinancialAccount.create(tenantId, command.name(), command.type());
        repository.save(account);
        flushOrDuplicateName();
        return toResponse(account);
    }

    /**
     * Substitui nome e tipo, sem auditoria (RN-70). O saldo inicial é uma movimentação, auditada como as
     * outras (RN-03). A conta de cartão é editada pelo cartão, e nenhuma conta vira cartão (RN-90).
     */
    @Transactional
    public AccountResponse updateAccount(UUID id, AccountCommand command) {
        FinancialAccount account = findForUpdate(id);
        if (!account.isActive()) {
            throw AccountException.archived();
        }
        if (account.getType() == AccountType.CREDIT_CARD) {
            throw AccountException.cardAccount();
        }
        if (command.type() == AccountType.CREDIT_CARD) {
            throw AccountException.invalid(Map.of("type", "Uma conta não vira cartão."));
        }
        if (repository.existsByNameIgnoreCaseAndIdNot(command.name(), id)) {
            throw AccountException.duplicateName();
        }
        account.update(command.name(), command.type());
        flushOrDuplicateName();
        return toResponse(account);
    }

    /**
     * Cria a conta de um cartão novo, na transação de quem cria o cartão (RN-90), e devolve o id. O nome é único
     * entre todas as contas.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createCardAccount(String name) {
        UUID tenantId = TenantContextHolder.require();
        if (repository.existsByNameIgnoreCase(name)) {
            throw AccountException.duplicateName();
        }
        FinancialAccount account = FinancialAccount.create(tenantId, name, AccountType.CREDIT_CARD);
        repository.save(account);
        flushOrDuplicateName();
        return account.getId();
    }

    /** Renomeia a conta de um cartão, na transação de quem edita o cartão. Arquivada não muda (RN-01). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void renameCardAccount(UUID accountId, String name) {
        FinancialAccount account = findForUpdate(accountId);
        if (!account.isActive()) {
            throw AccountException.archived();
        }
        if (repository.existsByNameIgnoreCaseAndIdNot(name, accountId)) {
            throw AccountException.duplicateName();
        }
        account.update(name, AccountType.CREDIT_CARD);
        flushOrDuplicateName();
    }

    /** Arquiva a conta; só com saldo atual zero (RN-01). Arquivar uma conta já arquivada não muda nada. */
    @Transactional
    public AccountResponse archiveAccount(UUID id) {
        FinancialAccount account = findForUpdate(id);
        if (account.isActive()) {
            if (position(account).balance().signum() != 0) {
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
        return repository.findByIdForShare(id).map(account -> new AccountSummary(account.getId(), account.isActive(),
                account.getType() == AccountType.CREDIT_CARD));
    }

    /** Saldo atual e saldo inicial da conta (RN-03), calculados a partir das movimentações. */
    private AccountPosition position(FinancialAccount account) {
        return movements.positions(List.of(account.getId())).getOrDefault(account.getId(), AccountPosition.NONE);
    }

    private FinancialAccount find(UUID id) {
        return repository.findById(id).orElseThrow(AccountException::notFound);
    }

    /** Para alterar: trava a linha, para que cliques duplos e abas paralelas decidam um de cada vez. */
    private FinancialAccount findForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).orElseThrow(AccountException::notFound);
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
        return AccountResponse.from(account, position(account));
    }

    private static Map<String, Object> snapshot(FinancialAccount account) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", account.getName());
        values.put("type", account.getType().name());
        values.put("active", account.isActive());
        return values;
    }
}
