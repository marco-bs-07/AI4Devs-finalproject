package cl.bancoaustral.tav.msbancos.infrastructure.web;

import cl.bancoaustral.tav.msbancos.domain.Banco;
import java.util.List;

public record BancoResponse(String codigo, String nombre, String rut, boolean vigente,
                            List<ServicioResponse> servicios) {

    public record ServicioResponse(String servicio, boolean habilitado) {
    }

    static BancoResponse de(Banco b) {
        return new BancoResponse(b.codigo(), b.nombre(), b.rut(), b.vigente(),
                b.habilitaciones().entrySet().stream()
                        .map(e -> new ServicioResponse(e.getKey().name(), e.getValue()))
                        .toList());
    }
}
