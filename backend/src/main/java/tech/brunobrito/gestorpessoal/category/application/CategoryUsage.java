package tech.brunobrito.gestorpessoal.category.application;

import java.util.UUID;

/**
 * Se uma categoria está em uso (RN-02). Declarada aqui e implementada pelo módulo de movimentações,
 * para que o módulo de categorias não dependa dele.
 */
public interface CategoryUsage {

    /** Existe movimentação com a categoria, mesmo cancelada. */
    boolean isUsed(UUID categoryId);
}
