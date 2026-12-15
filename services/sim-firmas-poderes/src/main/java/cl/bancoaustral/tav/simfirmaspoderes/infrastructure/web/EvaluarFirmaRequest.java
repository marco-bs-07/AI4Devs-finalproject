package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /poderes/evaluar-firma (readme §2.2). Un solo error por campo: el vacío lo informa {@code @NotBlank}
 * (OBLIGATORIO) y el formato, {@code @Pattern}/{@code @RutValido} (VALOR_INVALIDO). {@code firmantesPrevios}
 * ausente o null equivale a [] (spec HU-12b).
 */
public record EvaluarFirmaRequest(
        @NotBlank @Pattern(regexp = "^(\\s*|[0-9]{1,20})$") String cuenta,
        @NotNull @Min(1) @Max(EvaluarFirmaRequest.MONTO_MAXIMO) Long monto,
        @NotBlank @RutValido String rutFirmante,
        @Size(max = EvaluarFirmaRequest.MAXIMO_PREVIOS) List<@NotBlank @RutValido String> firmantesPrevios) {

    static final long MONTO_MAXIMO = 999_999_999_999_999L;
    static final int MAXIMO_PREVIOS = 20;

    public List<String> firmantesPreviosONada() {
        return firmantesPrevios == null ? List.of() : firmantesPrevios;
    }
}
