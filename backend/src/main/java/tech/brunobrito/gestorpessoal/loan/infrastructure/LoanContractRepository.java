package tech.brunobrito.gestorpessoal.loan.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.loan.domain.LoanContract;

/** Contratos de empréstimo do tenant (RLS). */
public interface LoanContractRepository extends JpaRepository<LoanContract, UUID> {

    List<LoanContract> findAllByOrderByCreatedAtDescIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from LoanContract c where c.id = :id")
    Optional<LoanContract> findByIdForUpdate(@Param("id") UUID id);
}
