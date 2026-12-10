package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.RecurrenceRule;

/** Regras de recorrência do tenant ativo: o filtro vem do RLS. */
public interface RecurrenceRuleRepository extends JpaRepository<RecurrenceRule, UUID> {

    /** Lê a regra travando a linha: alteração, encerramento e geração da mesma regra esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecurrenceRule r where r.id = :id")
    Optional<RecurrenceRule> findByIdForUpdate(@Param("id") UUID id);

    /** Regras ativas com ocorrência a gerar até {@code until}, travadas em ordem de id (RN-24). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecurrenceRule r where r.active = true and r.nextOccurrence <= :until order by r.id")
    List<RecurrenceRule> findDueForUpdate(@Param("until") LocalDate until);

    /** Alguma regra (mesmo encerrada) usa a categoria (RN-02). */
    boolean existsByCategoryId(UUID categoryId);
}
