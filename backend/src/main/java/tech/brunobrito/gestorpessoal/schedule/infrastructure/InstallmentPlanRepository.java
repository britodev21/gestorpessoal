package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentPlan;
import tech.brunobrito.gestorpessoal.schedule.domain.PlanSource;

/** Parcelamentos do tenant ativo: o filtro vem do RLS. */
public interface InstallmentPlanRepository extends JpaRepository<InstallmentPlan, UUID> {

    /** Lê o plano travando a linha: dois cancelamentos do mesmo plano esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InstallmentPlan p where p.id = :id")
    Optional<InstallmentPlan> findByIdForUpdate(@Param("id") UUID id);

    /** Os parcelamentos de uma origem, na ordem pedida. */
    List<InstallmentPlan> findBySourceType(PlanSource sourceType, Sort sort);

    /** O plano da compra parcelada no cartão, travado (RN-98). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InstallmentPlan p where p.transactionId = :transactionId")
    Optional<InstallmentPlan> findByTransactionIdForUpdate(@Param("transactionId") UUID transactionId);

    /** Algum parcelamento (mesmo cancelado) usa a categoria (RN-02). */
    boolean existsByCategoryId(UUID categoryId);

    /** O plano de cada contrato de empréstimo pedido (RN-100). */
    List<InstallmentPlan> findByLoanContractIdIn(Collection<UUID> loanContractIds);

    /** O plano do contrato, travado para o cancelamento (RN-106). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InstallmentPlan p where p.loanContractId = :contractId")
    Optional<InstallmentPlan> findByLoanContractIdForUpdate(@Param("contractId") UUID contractId);
}
