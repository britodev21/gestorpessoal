package tech.brunobrito.gestorpessoal.account.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;

/** Contas do tenant ativo: o filtro vem do RLS. */
public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, UUID> {

    @Query("select a from FinancialAccount a order by lower(a.name), a.id")
    List<FinancialAccount> findAllOrderedByName();

    /** Lê a conta travando a linha até o fim da transação: alterações concorrentes esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from FinancialAccount a where a.id = :id")
    Optional<FinancialAccount> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Lê a conta com trava compartilhada ({@code FOR SHARE}) até o fim da transação: lançamentos na
     * mesma conta não se bloqueiam, mas arquivar (que trava para alterar) espera por eles, e vice-versa.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select a from FinancialAccount a where a.id = :id")
    Optional<FinancialAccount> findByIdForShare(@Param("id") UUID id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}
