package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.transaction.domain.FinancialTransaction;

/** Movimentações do tenant ativo: o filtro vem do RLS. */
public interface FinancialTransactionRepository
        extends JpaRepository<FinancialTransaction, UUID>, JpaSpecificationExecutor<FinancialTransaction> {

    /** Lê a movimentação travando a linha até o fim da transação: alterações concorrentes esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from FinancialTransaction t where t.id = :id")
    Optional<FinancialTransaction> findByIdForUpdate(@Param("id") UUID id);

    /** Dos ids informados, os de movimentações não canceladas. */
    @Query("select t.id from FinancialTransaction t where t.id in :ids "
            + "and t.status = tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus.POSTED")
    Set<UUID> findPostedIds(@Param("ids") Collection<UUID> ids);

    /** Alguma movimentação (mesmo cancelada) usa a categoria. */
    boolean existsByCategoryId(UUID categoryId);

    /** A conta já tem um saldo inicial não cancelado (RN-03: no máximo um por conta). */
    @Query("select count(t) > 0 from FinancialTransaction t where t.accountId = :accountId "
            + "and t.type = tech.brunobrito.gestorpessoal.transaction.domain.TransactionType.OPENING_BALANCE "
            + "and t.status = tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus.POSTED")
    boolean existsPostedOpening(@Param("accountId") UUID accountId);

    /** Dos fingerprints informados, os que já estão em alguma movimentação, mesmo cancelada (RN-54, RN-59). */
    @Query("select t.importFingerprint from FinancialTransaction t where t.importFingerprint in :fingerprints")
    Set<String> findImportFingerprints(@Param("fingerprints") Collection<String> fingerprints);

    /** Movimentações não canceladas que mexem na conta (saindo ou entrando) no período, para a RN-55. */
    @Query("select t from FinancialTransaction t where (t.accountId = :accountId or t.destinationAccountId = :accountId) "
            + "and t.date between :from and :to "
            + "and t.status = tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus.POSTED")
    List<FinancialTransaction> findPostedTouching(@Param("accountId") UUID accountId, @Param("from") LocalDate from,
                                                  @Param("to") LocalDate to);

    /** Soma dos estornos não cancelados de cada compra pedida (RN-111): linhas [compra, soma]. */
    @Query("select t.refundedTransactionId, sum(t.amount) from FinancialTransaction t "
            + "where t.refundedTransactionId in :purchaseIds "
            + "and t.status = tech.brunobrito.gestorpessoal.transaction.domain.TransactionStatus.POSTED "
            + "group by t.refundedTransactionId")
    List<Object[]> sumPostedRefunds(@Param("purchaseIds") Collection<UUID> purchaseIds);

    /** Receitas e despesas com categoria, das mais novas às mais antigas, para sugerir a categoria na importação. */
    @Query("select t from FinancialTransaction t where t.categoryId is not null and t.type in "
            + "(tech.brunobrito.gestorpessoal.transaction.domain.TransactionType.INCOME, "
            + "tech.brunobrito.gestorpessoal.transaction.domain.TransactionType.EXPENSE) "
            + "order by t.date desc, t.createdAt desc")
    List<FinancialTransaction> findRecentCategorized(Pageable page);
}
