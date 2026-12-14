package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.application.ListarCuentasUseCase;
import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /cuentas (readme §2.2). Exige JWT interno de usuario; no valida pertenencia (spec HU-12a). */
@RestController
public class CuentasController {

    private final ListarCuentasUseCase listarCuentas;

    public CuentasController(ListarCuentasUseCase listarCuentas) {
        this.listarCuentas = listarCuentas;
    }

    @Operation(summary = "Cuentas de un titular (RUT sin puntos y con guion), ordenadas por número")
    @GetMapping("/cuentas")
    public List<CuentaResponse> cuentas(@RequestParam(required = false) String rutTitular) {
        if (rutTitular == null || rutTitular.isEmpty()) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("rutTitular", "OBLIGATORIO")));
        }
        return listarCuentas.ejecutar(rutTitular).stream().map(CuentaResponse::de).toList();
    }
}
