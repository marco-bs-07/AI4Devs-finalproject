package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Restricciones de la base de datos, numeración y atomicidad (spec HU-03, T5). */
class OperacionPersistenciaIT extends BaseOperacionesIT {

    @Autowired OperacionRepositoryAdapter repositorio;

    private Operacion nueva() {
        var datos = new DatosRegistro(LOS_ROBLES, new Rut("76123456-0"), ANA, "0011223344", new Rut("76543210-3"),
                "Servicios Andes SpA", "102", "Banco Cordillera", "987654321", new Monto(1),
                new FechaCurse(LocalDate.of(2026, 12, 15)), null);
        return Operacion.registrar(datos, clock);
    }

    private String insertar(String monto, String estado) {
        return """
                insert into operacion (id, empresa_id, rut_empresa, cuenta_cargo, rut_beneficiario, nombre_beneficiario,
                  banco_abono_codigo, banco_abono_nombre, cuenta_abono, monto, fecha_curse, estado, usuario_registro_id,
                  creado_en, actualizado_en)
                values (gen_random_uuid(), gen_random_uuid(), '76123456-0', '1', '76543210-3', 'X', '102', 'B', '2',
                  %s, current_date, '%s', gen_random_uuid(), now(), now())""".formatted(monto, estado);
    }

    @Test
    void laBaseRechazaMontoCeroYEstadoFueraDelCatalogo() {
        assertThatThrownBy(() -> jdbc.update(insertar("0", "REGISTRADA")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("operacion_monto_ck");
        assertThatThrownBy(() -> jdbc.update(insertar("1", "BORRADOR")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("operacion_estado_ck");
        assertThat(jdbc.update(insertar("1", "REGISTRADA"))).isEqualTo(1);
    }

    @Test
    void elNumeroLoAsignaLaBaseDesde1000YNoSePuedeForzar() {
        var op = nueva();
        var guardada = repositorio.registrar(op, op.eventoRegistro());
        assertThat(guardada.numero()).isGreaterThanOrEqualTo(1000L);

        assertThatThrownBy(() -> jdbc.update(insertar("1", "REGISTRADA").replace("insert into operacion (id,",
                "insert into operacion (numero, id,").replace("values (gen_random_uuid(),",
                "values (5, gen_random_uuid(),"))).isInstanceOf(Exception.class);
    }

    @Test
    void registrosEnParaleloObtienenNumerosDistintos() throws Exception {
        int hilos = 8;
        var listos = new CountDownLatch(1);
        List<Callable<Long>> tareas = new ArrayList<>();
        for (int i = 0; i < hilos; i++) {
            tareas.add(() -> {
                listos.await();
                var op = nueva();
                return repositorio.registrar(op, op.eventoRegistro()).numero();
            });
        }
        try (var ejecutor = Executors.newFixedThreadPool(hilos)) {
            var futuros = tareas.stream().map(ejecutor::submit).toList();
            listos.countDown();
            List<Long> numeros = new ArrayList<>();
            for (var f : futuros) {
                numeros.add(f.get());
            }
            assertThat(numeros).doesNotHaveDuplicates().hasSize(hilos);
        }
        assertThat(operaciones()).isEqualTo(hilos);
    }

    @Test
    void siFallaElHistorialNoQuedaLaOperacion() {
        var op = nueva();
        var eventoInvalido = new EventoHistorial(UUID.randomUUID(), op.id(), null, EstadoOperacion.REGISTRADA,
                TipoEvento.REGISTRO, ANA, "x".repeat(256), op.creadoEn());

        assertThatThrownBy(() -> repositorio.registrar(op, eventoInvalido))
                .hasMessageNotContaining("0011223344")
                .rootCause().isInstanceOf(IllegalStateException.class).hasNoCause();
        assertThat(operaciones()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from historial_estado", Integer.class)).isZero();
    }
}
