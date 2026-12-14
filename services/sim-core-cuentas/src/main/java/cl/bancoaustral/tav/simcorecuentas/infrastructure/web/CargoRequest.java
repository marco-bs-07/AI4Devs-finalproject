package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** POST /cargos (readme §2.2). Monto máximo: lo que cabe en numeric(15,0). */
public record CargoRequest(
        @NotNull UUID idOperacion,
        @NotBlank @Pattern(regexp = "^[0-9]{1,20}$") String cuenta,
        @NotNull @Min(1) @Max(CargoRequest.MONTO_MAXIMO) Long monto) {

    static final long MONTO_MAXIMO = 999_999_999_999_999L;
}
