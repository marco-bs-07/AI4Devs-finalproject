package cl.bancoaustral.tav.msoperaciones.application;

/**
 * Resumen de una corrida de la caducidad (HU-08): caducadas, omitidas (otra acción la cambió y ya no es caducable,
 * o siguió en conflicto tras el reintento) y fallidas (error inesperado en esa operación).
 */
public record ResultadoCaducidad(int caducadas, int omitidas, int fallidas) {
}
