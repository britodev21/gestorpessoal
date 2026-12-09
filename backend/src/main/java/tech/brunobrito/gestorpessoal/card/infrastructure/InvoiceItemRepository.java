package tech.brunobrito.gestorpessoal.card.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import tech.brunobrito.gestorpessoal.card.domain.InvoiceItem;

/** Itens de fatura do tenant ativo: o filtro vem do RLS. Só leitura e inserção. */
public interface InvoiceItemRepository extends JpaRepository<InvoiceItem, UUID> {

    List<InvoiceItem> findByTransactionIdIn(Collection<UUID> transactionIds);

    List<InvoiceItem> findByInvoiceIdIn(Collection<UUID> invoiceIds);
}
