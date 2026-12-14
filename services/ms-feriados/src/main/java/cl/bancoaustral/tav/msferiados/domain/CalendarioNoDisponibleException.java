package cl.bancoaustral.tav.msferiados.domain;

/** No hay feriados cargados para el año: no se puede afirmar que un día sea hábil (se falla de forma segura). */
public class CalendarioNoDisponibleException extends RuntimeException {
    public CalendarioNoDisponibleException(int anio) {
        super("No hay calendario de feriados cargado para " + anio);
    }
}
