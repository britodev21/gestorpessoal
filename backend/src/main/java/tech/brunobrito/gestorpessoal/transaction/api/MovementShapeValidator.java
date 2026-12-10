package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import tech.brunobrito.gestorpessoal.transaction.domain.TransactionType;

/**
 * Valida {@link MovementShape}. Sem tipo, aplica as regras comuns, para o 400 trazer todos os erros de uma
 * vez. Valor nulo fica para o {@code @NotNull} do campo.
 */
public class MovementShapeValidator implements ConstraintValidator<MovementShape, TransactionRequest> {

    @Override
    public boolean isValid(TransactionRequest request, ConstraintValidatorContext context) {
        if (request == null || request.type() == TransactionType.OPENING_BALANCE) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        boolean valid = true;
        if (request.amount() != null && request.amount().signum() <= 0) {
            violation(context, "amount", "O valor deve ser maior que zero.");
            valid = false;
        }
        if (request.description() == null || request.description().isEmpty()) {
            violation(context, "description", "Informe a descrição.");
            valid = false;
        }
        return valid;
    }

    private static void violation(ConstraintValidatorContext context, String field, String message) {
        context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
    }
}
