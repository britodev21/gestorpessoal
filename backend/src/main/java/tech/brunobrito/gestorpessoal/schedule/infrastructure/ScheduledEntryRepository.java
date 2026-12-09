package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus;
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

    /**
     * Os lançamentos pendentes (sem quitação) de uma regra, travados em ordem de id. Uma quitação que
     * termina enquanto se espera a trava tira o lançamento da lista (o PostgreSQL reavalia a condição).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ScheduledEntry e where e.recurrenceRuleId = :ruleId "
            + "and e.status = tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus.PENDING order by e.id")
    List<ScheduledEntry> findPendingOfRuleForUpdate(@Param("ruleId") UUID ruleId);

    /** Os lançamentos das parcelas pedidas. */
    List<ScheduledEntry> findByInstallmentIdIn(Collection<UUID> installmentIds);

    /** Os lançamentos pendentes (sem quitação) das parcelas pedidas, travados em ordem de id (RN-35). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ScheduledEntry e where e.installmentId in :installmentIds "
            + "and e.status = tech.brunobrito.gestorpessoal.schedule.domain.EntryStatus.PENDING order by e.id")
    List<ScheduledEntry> findPendingOfInstallmentsForUpdate(@Param("installmentIds") Collection<UUID> installmentIds);

    /** Os lançamentos com as situações pedidas (em aberto: pendente e parcial). */
    List<ScheduledEntry> findByStatusIn(Collection<EntryStatus> statuses);

    /** Os primeiros lançamentos com as situações pedidas, por vencimento e id. */
    List<ScheduledEntry> findByStatusInOrderByDueDateAscIdAsc(Collection<EntryStatus> statuses, Pageable page);

    /** Os lançamentos que vencem no período, menos os da situação pedida, por vencimento e id. */
    List<ScheduledEntry> findByDueDateBetweenAndStatusNotOrderByDueDateAscIdAsc(LocalDate from, LocalDate to,
                                                                               EntryStatus status);

    /** Os lançamentos das faturas pedidas (um por fatura, RN-94). */
    List<ScheduledEntry> findByInvoiceIdIn(Collection<UUID> invoiceIds);

    /** O lançamento da fatura, travado: compras, cancelamentos e quitações da mesma fatura esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ScheduledEntry e where e.invoiceId = :invoiceId")
    Optional<ScheduledEntry> findByInvoiceIdForUpdate(@Param("invoiceId") UUID invoiceId);

    /** A ocorrência mais recente já gerada pela regra, cancelada ou não. */
    @Query("select max(e.recurrenceDate) from ScheduledEntry e where e.recurrenceRuleId = :ruleId")
    Optional<LocalDate> maxRecurrenceDate(@Param("ruleId") UUID ruleId);
}
