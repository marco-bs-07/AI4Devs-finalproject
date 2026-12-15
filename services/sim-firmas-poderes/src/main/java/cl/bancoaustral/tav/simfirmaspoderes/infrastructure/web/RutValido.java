package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import cl.bancoaustral.tav.simfirmaspoderes.domain.RutInvalidoException;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * RUT en el formato del sistema con módulo 11 ({@link Rut}). Null, vacío o solo espacios se consideran válidos: los informa
 * {@code @NotNull}/{@code @NotBlank}, para que cada campo tenga un solo error. Así el DV se valida junto con el resto
 * de los campos, en un único 400 (revisión adversarial HU-12b, hallazgos 3 y 4).
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = RutValido.Validador.class)
public @interface RutValido {

    String message() default "RUT inválido";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<RutValido, String> {
        @Override
        public boolean isValid(String valor, ConstraintValidatorContext contexto) {
            if (valor == null || valor.isBlank()) {
                return true;
            }
            try {
                new Rut(valor);
                return true;
            } catch (RutInvalidoException e) {
                return false;
            }
        }
    }
}
