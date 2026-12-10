package tech.brunobrito.gestorpessoal.importing.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.importing.domain.ImportBatch;

/** Lotes de importação do tenant ativo: o filtro vem do RLS. */
public interface ImportBatchRepository extends JpaRepository<ImportBatch, UUID> {

    List<ImportBatch> findAllByOrderByCreatedAtDescIdDesc();

    /** Trava o lote: mapear, revisar, confirmar e cancelar nunca correm ao mesmo tempo no mesmo lote. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from ImportBatch b where b.id = :id")
    Optional<ImportBatch> findByIdForUpdate(@Param("id") UUID id);

    @Query("select count(b) > 0 from ImportBatch b where b.financialAccountId = :accountId "
            + "and b.fileSha256 = :sha and b.status in ('PROCESSING', 'READY', 'CONFIRMED')")
    boolean existsActive(@Param("accountId") UUID accountId, @Param("sha") String sha);
}
