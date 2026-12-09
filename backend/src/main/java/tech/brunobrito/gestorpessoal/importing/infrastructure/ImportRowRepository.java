package tech.brunobrito.gestorpessoal.importing.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;

/** Linhas dos lotes do tenant ativo: o filtro vem do RLS. */
public interface ImportRowRepository extends JpaRepository<ImportRow, UUID> {

    List<ImportRow> findByImportBatchIdOrderByRowNumber(UUID importBatchId);

    Optional<ImportRow> findByIdAndImportBatchId(UUID id, UUID importBatchId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ImportRow r where r.importBatchId = :batchId")
    void deleteByBatch(@Param("batchId") UUID batchId);
}
