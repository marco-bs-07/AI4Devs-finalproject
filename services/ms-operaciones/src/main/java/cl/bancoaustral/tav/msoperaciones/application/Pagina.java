package cl.bancoaustral.tav.msoperaciones.application;

import java.util.List;
import java.util.function.Function;

/** Una página de resultados (HU-06). {@code pagina} empieza en 0; sin resultados, totalPaginas es 0. */
public record Pagina<T>(List<T> contenido, int pagina, int tamano, long totalElementos) {

    public Pagina {
        contenido = List.copyOf(contenido);
    }

    public long totalPaginas() {
        return (totalElementos + tamano - 1) / tamano;
    }

    public <R> Pagina<R> mapear(Function<T, R> f) {
        return new Pagina<>(contenido.stream().map(f).toList(), pagina, tamano, totalElementos);
    }
}
