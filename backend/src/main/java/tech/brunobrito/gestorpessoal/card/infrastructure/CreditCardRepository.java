package tech.brunobrito.gestorpessoal.card.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import tech.brunobrito.gestorpessoal.card.domain.CreditCard;

/** Cartões do tenant ativo: o filtro vem do RLS. */
public interface CreditCardRepository extends JpaRepository<CreditCard, UUID> {

    /** Lê o cartão travando a linha: compras, cancelamentos e edições do mesmo cartão esperam a vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditCard c where c.id = :id")
    Optional<CreditCard> findByIdForUpdate(@Param("id") UUID id);

    Optional<CreditCard> findByAccountId(UUID accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CreditCard c where c.accountId = :accountId")
    Optional<CreditCard> findByAccountIdForUpdate(@Param("accountId") UUID accountId);

    List<CreditCard> findAllByOrderByCreatedAtAsc();
}
