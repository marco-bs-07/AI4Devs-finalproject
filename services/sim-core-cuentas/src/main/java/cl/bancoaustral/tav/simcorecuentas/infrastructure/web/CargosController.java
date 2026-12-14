package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.application.CargarUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.ComandoCargo;
import cl.bancoaustral.tav.simcorecuentas.application.ConsultarCargoUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.ReversarCargoUseCase;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Cargos y reversas del core (readme §2.2, RN-18, RN-19). Exigen JWT interno de usuario. */
@RestController
public class CargosController {

    private final CargarUseCase cargar;
    private final ConsultarCargoUseCase consultar;
    private final ReversarCargoUseCase reversar;

    public CargosController(CargarUseCase cargar, ConsultarCargoUseCase consultar, ReversarCargoUseCase reversar) {
        this.cargar = cargar;
        this.consultar = consultar;
        this.reversar = reversar;
    }

    @Operation(summary = "Cargo idempotente por idOperacion: OK, SALDO_INSUFICIENTE o CUENTA_BLOQUEADA (200)")
    @PostMapping("/cargos")
    public CargoResponse cargar(@Valid @RequestBody CargoRequest request) {
        return CargoResponse.de(cargar.ejecutar(new ComandoCargo(request.idOperacion(), request.cuenta(),
                request.monto())));
    }

    @Operation(summary = "Estado del cargo de una operación (APLICADO o REVERSADO), para la conciliación")
    @GetMapping("/cargos/{idOperacion}")
    public DetalleCargoResponse cargo(@PathVariable UUID idOperacion) {
        return DetalleCargoResponse.de(consultar.ejecutar(idOperacion));
    }

    @Operation(summary = "Reversa idempotente del cargo de una operación: REVERSADA o NO_APLICA")
    @PostMapping("/cargos/{idOperacion}/reversa")
    public ReversaResponse reversa(@PathVariable UUID idOperacion) {
        return ReversaResponse.de(reversar.ejecutar(idOperacion));
    }
}
