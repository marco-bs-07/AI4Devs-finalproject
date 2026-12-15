package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /poderes/evaluar-firma (readme §2.2). El formato del RUT se valida aquí; el módulo 11, en {@code Rut}.
 * {@code firmantesPrevios} ausente o null equivale a [] (spec HU-12b).
 */
public record EvaluarFirmaRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{1,20}$") String cuenta,
        @NotNull @Min(1) @Max(EvaluarFirmaRequest.MONTO_MAXIMO) Long monto,
        @NotBlank @Pattern(regexp = EvaluarFirmaRequest.FORMATO_RUT) String rutFirmante,
        @Size(max = EvaluarFirmaRequest.MAXIMO_PREVIOS)
                List<@NotNull @Pattern(regexp = EvaluarFirmaRequest.FORMATO_RUT) String> firmantesPrevios) {

    static final long MONTO_MAXIMO = 999_999_999_999_999L;
    static final int MAXIMO_PREVIOS = 20;
    static final String FORMATO_RUT = "^[1-9][0-9]{0,7}-[0-9K]$";

    public List<String> firmantesPreviosONada() {
        return firmantesPrevios == null ? List.of() : firmantesPrevios;
    }
}
