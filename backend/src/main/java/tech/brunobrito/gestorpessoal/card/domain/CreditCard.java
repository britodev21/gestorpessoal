package tech.brunobrito.gestorpessoal.card.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * Cartão de crédito: os dados de uma conta {@code CREDIT_CARD} (RN-90, docs/database.md §3.8). Tabela com RLS.
 * O nome e a situação (ativo ou arquivado) são os da conta.
 */
@Entity
@Table(name = "credit_cards")
public class CreditCard {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "financial_account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CardBrand brand;

    @Column(name = "credit_limit", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditLimit;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "closing_day", nullable = false)
    private int closingDay;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "due_day", nullable = false)
    private int dueDay;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CreditCard() {
    }

    public static CreditCard create(UUID tenantId, UUID accountId, CardBrand brand, BigDecimal creditLimit,
                                    int closingDay, int dueDay) {
        CreditCard card = new CreditCard();
        card.tenantId = tenantId;
        card.accountId = accountId;
        card.update(brand, creditLimit, closingDay, dueDay);
        return card;
    }

    /** Novos dias valem só para as faturas criadas depois (decisão 80). */
    public void update(CardBrand brand, BigDecimal creditLimit, int closingDay, int dueDay) {
        this.brand = brand;
        this.creditLimit = creditLimit;
        this.closingDay = closingDay;
        this.dueDay = dueDay;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getAccountId() { return accountId; }
    public CardBrand getBrand() { return brand; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public int getClosingDay() { return closingDay; }
    public int getDueDay() { return dueDay; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
