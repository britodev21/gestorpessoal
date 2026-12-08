package tech.brunobrito.gestorpessoal.transaction.api;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Regras do corpo que dependem do tipo: fora do saldo inicial, o valor é maior que zero (RN-04) e a
 * descrição é obrigatória. Os erros saem nos campos {@code amount} e {@code description}, junto com os
 * das outras anotações.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = MovementShapeValidator.class)
public @interface MovementShape {

    String message() default "Dados inválidos.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
