package cl.bancoaustral.tav.msoperaciones.application.port.out;

import java.util.UUID;

/** Cargo y reversa en el core (sim-core-cuentas: POST /cargos y POST /cargos/{id}/reversa; readme §2.2). */
public interface CargoPort {

    /** Resultado cerrado del cargo (spec HU-05): el caso de uso decide qué hacer con cada uno. */
    enum ResultadoCargo {
        /** El cargo se aplicó. */
        OK,
        SALDO_INSUFICIENTE,
        CUENTA_BLOQUEADA,
        /** No se sabe si el core aplicó el cargo (timeout de lectura, conexión cortada, 5xx, fuera de contrato). */
        INCIERTO,
        /** 409 CARGO_REVERSADO: la operación ya tiene una reversa; no hay cargo. */
        YA_REVERSADO,
        /** 404 CUENTA_NO_ENCONTRADA: no hubo cargo. */
        CUENTA_NO_ENCONTRADA,
        /** 409 CARGO_INCONSISTENTE: ya hay un cargo de esta operación con otra cuenta u otro monto. */
        INCONSISTENTE,
        /** La petición no salió (conexión rechazada, timeout de conexión o host que no resuelve). */
        NO_ENVIADO
    }

    enum ResultadoReversa { REVERSADA, NO_APLICA }

    /** Nunca lanza por errores de comunicación: los clasifica en {@link ResultadoCargo}. */
    ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto);

    /**
     * @throws cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException si la reversa no se confirmó
     */
    ResultadoReversa reversar(UUID idOperacion);
}
