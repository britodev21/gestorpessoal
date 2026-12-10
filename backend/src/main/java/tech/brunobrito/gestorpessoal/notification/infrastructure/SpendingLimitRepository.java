package tech.brunobrito.gestorpessoal.notification.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.notification.domain.SpendingLimit;

public interface SpendingLimitRepository extends JpaRepository<SpendingLimit, UUID> {

    List<SpendingLimit> findAllByOrderByCreatedAtAscIdAsc();

    boolean existsByCategoryIdIsNull();

    boolean existsByCategoryId(UUID categoryId);
}
