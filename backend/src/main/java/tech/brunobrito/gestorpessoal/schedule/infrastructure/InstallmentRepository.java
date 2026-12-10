package tech.brunobrito.gestorpessoal.schedule.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.schedule.domain.Installment;

/** Parcelas (cronograma original) do tenant ativo: o filtro vem do RLS. */
public interface InstallmentRepository extends JpaRepository<Installment, UUID> {

    /** As parcelas dos planos pedidos, pelo número. */
    List<Installment> findByPlanIdInOrderByNumber(Collection<UUID> planIds);
}
