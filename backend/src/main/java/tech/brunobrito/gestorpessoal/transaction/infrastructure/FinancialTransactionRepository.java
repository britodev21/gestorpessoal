package tech.brunobrito.gestorpessoal.transaction.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
}
