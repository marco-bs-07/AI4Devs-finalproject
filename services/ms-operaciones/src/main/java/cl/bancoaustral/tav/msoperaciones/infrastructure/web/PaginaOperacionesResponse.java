package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.Pagina;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.List;

/** Página del listado (HU-06): {@code pagina} desde 0; sin resultados, totalPaginas es 0. */
public record PaginaOperacionesResponse(List<OperacionResumenResponse> contenido, int pagina, int tamano,
        long totalElementos, long totalPaginas) {

    static PaginaOperacionesResponse de(Pagina<Operacion> p) {
        var filas = p.mapear(OperacionResumenResponse::de);
        return new PaginaOperacionesResponse(filas.contenido(), p.pagina(), p.tamano(), p.totalElementos(),
                p.totalPaginas());
    }
}
