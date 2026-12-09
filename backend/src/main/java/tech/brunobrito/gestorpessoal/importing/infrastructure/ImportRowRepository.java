package tech.brunobrito.gestorpessoal.importing.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.importing.domain.ImportRow;

/** Linhas dos lotes do tenant ativo: o filtro vem do RLS. */
public interface ImportRowRepository extends JpaRepository<ImportRow, UUID> {

    List<ImportRow> findByImportBatchIdOrderByRowNumber(UUID importBatchId);

    Optional<ImportRow> findByIdAndImportBatchId(UUID id, UUID importBatchId);

    /** Quantas linhas de cada lote estão em cada situação, para a lista de importações. */
    @Query("select new tech.brunobrito.gestorpessoal.importing.infrastructure.StatusCount(r.importBatchId, r.status, "
            + "count(r)) from ImportRow r group by r.importBatchId, r.status")
    List<StatusCount> countByBatchAndStatus();
}
