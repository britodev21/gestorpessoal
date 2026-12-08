package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.InstallmentPlan;

/** Parcelamentos do tenant ativo: o filtro vem do RLS. */
public interface InstallmentPlanRepository extends JpaRepository<InstallmentPlan, UUID> {

    /** Lê o plano travando a linha: dois cancelamentos do mesmo plano esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from InstallmentPlan p where p.id = :id")
    Optional<InstallmentPlan> findByIdForUpdate(@Param("id") UUID id);

    /** Algum parcelamento (mesmo cancelado) usa a categoria (RN-02). */
    boolean existsByCategoryId(UUID categoryId);
}
