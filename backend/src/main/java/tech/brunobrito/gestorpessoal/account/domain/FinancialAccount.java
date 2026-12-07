package tech.brunobrito.gestorpessoal.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Conta financeira de um tenant (docs/database.md §3.3). Tabela com RLS. O saldo não é guardado:
 * é calculado a partir do saldo inicial e das movimentações (RN-03).
 */
@Entity
@Table(name = "financial_accounts")
public class FinancialAccount {

    private static final String CURRENCY = "BRL";

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 30)
    private AccountType type;

    @Column(name = "initial_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal initialBalance;

    @Column(name = "initial_balance_date", nullable = false)
    private LocalDate initialBalanceDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected FinancialAccount() {
    }

    public static FinancialAccount create(UUID tenantId, String name, AccountType type, BigDecimal initialBalance,
                                          LocalDate initialBalanceDate) {
        FinancialAccount account = new FinancialAccount();
        account.tenantId = tenantId;
        account.currency = CURRENCY;
        account.active = true;
        account.update(name, type, initialBalance, initialBalanceDate);
        return account;
    }

    public void update(String name, AccountType type, BigDecimal initialBalance, LocalDate initialBalanceDate) {
        this.name = name;
        this.type = type;
        this.initialBalance = initialBalance;
        this.initialBalanceDate = initialBalanceDate;
    }

    public void archive() {
        active = false;
    }

    public void reactivate() {
        active = true;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public String getName() { return name; }
    public AccountType getType() { return type; }
    public BigDecimal getInitialBalance() { return initialBalance; }
    public LocalDate getInitialBalanceDate() { return initialBalanceDate; }
    public String getCurrency() { return currency; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
