package tech.brunobrito.gestorpessoal.account.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import tech.brunobrito.gestorpessoal.account.domain.FinancialAccount;

/** Contas do tenant ativo: o filtro vem do RLS. */
public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, UUID> {

    @Query("select a from FinancialAccount a order by lower(a.name), a.id")
    List<FinancialAccount> findAllOrderedByName();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);
}
