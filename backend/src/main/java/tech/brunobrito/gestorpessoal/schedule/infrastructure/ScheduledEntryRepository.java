package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.ScheduledEntry;

/** Lançamentos previstos do tenant ativo: o filtro vem do RLS. */
public interface ScheduledEntryRepository
        extends JpaRepository<ScheduledEntry, UUID>, JpaSpecificationExecutor<ScheduledEntry> {

    /** Lê o lançamento travando a linha até o fim da transação: alterações concorrentes esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ScheduledEntry e where e.id = :id")
    Optional<ScheduledEntry> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Trava vários lançamentos em ordem de id, para duas quitações nunca travarem em ordens opostas
     * (RN-15). Os que não existem no tenant ficam de fora.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ScheduledEntry e where e.id in :ids order by e.id")
    List<ScheduledEntry> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

    /** Algum lançamento (mesmo cancelado) usa a categoria (RN-02). */
    boolean existsByCategoryId(UUID categoryId);

    /** Os lançamentos gerados por uma regra, do vencimento mais distante ao mais antigo. */
    List<ScheduledEntry> findByRecurrenceRuleIdOrderByDueDateDescIdDesc(UUID recurrenceRuleId);
}
