package tech.brunobrito.gestorpessoal.schedule.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.category.application.CategoryUsage;
import tech.brunobrito.gestorpessoal.schedule.infrastructure.ScheduledEntryRepository;

/**
 * O que outros módulos precisam saber dos lançamentos previstos. Não depende de {@link ScheduleService},
 * para que quem o usa (categorias, movimentações) não forme ciclo entre beans.
 */
@Service
public class ScheduleQueries implements CategoryUsage {

    private final ScheduledEntryRepository entries;

    public ScheduleQueries(ScheduledEntryRepository entries) {
        this.entries = entries;
    }

    /** Uma categoria usada por algum lançamento previsto, mesmo cancelado, não muda de tipo (RN-02). */
    @Override
    @Transactional(readOnly = true)
    public boolean isUsed(UUID categoryId) {
        return entries.existsByCategoryId(categoryId);
    }
}
