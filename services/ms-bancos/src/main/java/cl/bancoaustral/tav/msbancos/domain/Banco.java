package cl.bancoaustral.tav.msbancos.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Institución financiera del catálogo. Dos niveles de habilitación (decisión de Marco, spec HU-11):
 * {@code vigente} (el banco opera en general) y la habilitación por servicio (por ejemplo, deshabilitado para
 * LBTR y habilitado para TEF). Base de RN-06.
 */
public record Banco(String codigo, String nombre, String rut, boolean vigente, Map<Servicio, Boolean> habilitaciones) {

    public Banco {
        Objects.requireNonNull(codigo, "codigo");
        Objects.requireNonNull(nombre, "nombre");
        Objects.requireNonNull(rut, "rut");
        // Orden determinista (LBTR, TEF) e inmutable
        habilitaciones = Collections.unmodifiableMap(new EnumMap<>(
                habilitaciones.isEmpty() ? new EnumMap<Servicio, Boolean>(Servicio.class) : habilitaciones));
    }

    /** Opera en el servicio si está vigente, participa en él y está habilitado. */
    public boolean operaEn(Servicio servicio) {
        return vigente && habilitaciones.getOrDefault(servicio, false);
    }
}
