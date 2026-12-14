package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Solo documentación (springdoc): forma de RegistroOperacionRequest (readme §4). El controller lee el cuerpo como
 * texto para autorizar antes de interpretarlo y validar los tipos JSON por campo (LectorSolicitudRegistro).
 */
@Schema(name = "RegistroOperacionRequest", requiredProperties = {"cuentaCargo", "rutBeneficiario",
    "nombreBeneficiario", "bancoAbonoCodigo", "cuentaAbono", "monto", "fechaCurse"})
record RegistroOperacionRequestDoc(
        @Schema(pattern = "^[0-9]{1,20}$", example = "0011223344") String cuentaCargo,
        @Schema(description = "Módulo 11, sin puntos y con guion", example = "76543210-3") String rutBeneficiario,
        @Schema(minLength = 2, maxLength = 120, example = "Servicios Andes SpA") String nombreBeneficiario,
        @Schema(pattern = "^[0-9]{3}$", example = "102") String bancoAbonoCodigo,
        @Schema(pattern = "^[0-9]{1,20}$", example = "987654321") String cuentaAbono,
        @Schema(minimum = "1", maximum = "999999999999999", description = "Entero JSON en pesos",
                example = "120000000") long monto,
        @Schema(format = "date", description = "Hábil, entre hoy y hoy + 15 (Chile)", example = "2026-12-15")
                String fechaCurse,
        @Schema(maxLength = 100, nullable = true, example = "Pago proveedor") String glosa) {}
