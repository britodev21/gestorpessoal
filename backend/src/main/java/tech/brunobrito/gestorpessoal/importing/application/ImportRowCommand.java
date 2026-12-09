package tech.brunobrito.gestorpessoal.importing.application;

import java.util.UUID;

/**
 * Ajuste de uma linha na revisão (RN-56). Campos nulos ficam como estão; com {@code rowType}, o tipo é trocado junto
 * com o que ele pede (categoria, a outra conta ou o lançamento previsto), e o que não pertence ao tipo é limpo. Com
 * {@code applyToSimilar}, o tipo e a categoria (ou a outra conta) valem também para as linhas válidas com a mesma
 * descrição normalizada e a mesma direção.
 */
public record ImportRowCommand(String rowType, UUID categoryId, UUID counterpartAccountId, UUID scheduledEntryId,
                               String description, Boolean ignored, Boolean applyToSimilar) {
}
