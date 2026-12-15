package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/** GET /operaciones/bandeja-firma (spec HU-04: T10 y T16; decisiones 1 y 2). */
class BandejaFirmaIT extends BaseOperacionesIT {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 14);

    @Autowired ObjectMapper json;

    private List<String> idsEnBandeja(String token) throws Exception {
        var respuesta = enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token);
        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<String> ids = new ArrayList<>();
        json.readTree(respuesta.getBody()).forEach(n -> ids.add(n.get("id").asText()));
        return ids;
    }

    @Test
    void soloLasFirmablesAhoraDeLaEmpresaActivaYSinFirmaDelUsuarioPorFechaYNumero() throws Exception {
        UUID manana = operacion(LOS_ROBLES, 2_000_000, "FIRMA_PARCIAL", HOY.plusDays(1));
        UUID hoy = operacion(LOS_ROBLES, 1_000_000, "REGISTRADA", HOY);
        UUID hoy2 = operacion(LOS_ROBLES, 3_000_000, "REGISTRADA", HOY);
        operacion(LOS_ROBLES, 1_000_000, "FIRMADA", HOY);
        operacion(LOS_ROBLES, 1_000_000, "ANULADA", HOY);
        operacion(LOS_ROBLES, 1_000_000, "REGISTRADA", HOY.minusDays(1));
        operacion(PACIFICO, 1_000_000, "REGISTRADA", HOY);
        UUID firmadaPorCarla = operacion(LOS_ROBLES, 120_000_000, "FIRMA_PARCIAL", HOY);
        jdbc.update("insert into firma (id, operacion_id, usuario_id, rut_firmante, resultado, firmado_en) "
                + "values (gen_random_uuid(), ?, ?, '15975346-8', 'PARCIAL', now())", firmadaPorCarla, CARLA);

        assertThat(idsEnBandeja(token(carla())))
                .containsExactly(hoy.toString(), hoy2.toString(), manana.toString());
        // Diego no la firmó: sí la ve
        assertThat(idsEnBandeja(token(diego()))).contains(firmadaPorCarla.toString()).hasSize(4);
    }

    @Test
    void lasDeHoySalenDeLaBandejaDesdeLas16DeChile() throws Exception {
        UUID hoy = operacion(LOS_ROBLES, 1_000_000, "REGISTRADA", HOY);
        UUID manana = operacion(LOS_ROBLES, 1_000_000, "REGISTRADA", HOY.plusDays(1));

        reloj.fijar(LocalDateTime.of(2026, 12, 14, 15, 59, 59));
        assertThat(idsEnBandeja(token(bruno()))).containsExactly(hoy.toString(), manana.toString());

        reloj.fijar(LocalDateTime.of(2026, 12, 14, 16, 0, 0));
        assertThat(idsEnBandeja(token(bruno()))).containsExactly(manana.toString());

        // 23:59 de Chile (ya es el día siguiente en UTC): la de mañana sigue firmable
        reloj.fijar(LocalDateTime.of(2026, 12, 14, 23, 59, 0));
        assertThat(idsEnBandeja(token(bruno()))).containsExactly(manana.toString());
    }

    @Test
    void cadaFilaTraeLosCamposDelContrato() throws Exception {
        UUID op = operacion(LOS_ROBLES, 120_000_000, "REGISTRADA", HOY.plusDays(1));

        var respuesta = enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token(bruno()));
        JsonNode fila = json.readTree(respuesta.getBody()).get(0);

        assertThat(fila.get("id").asText()).isEqualTo(op.toString());
        assertThat(fila.get("numero").asLong()).isGreaterThanOrEqualTo(1000L);
        assertThat(fila.get("cuentaCargo").asText()).isEqualTo("0011223344");
        assertThat(fila.get("nombreBeneficiario").asText()).isEqualTo("Servicios Andes SpA");
        assertThat(fila.get("bancoAbonoNombre").asText()).isEqualTo("Banco Cordillera");
        assertThat(fila.get("monto").asLong()).isEqualTo(120_000_000L);
        assertThat(fila.get("fechaCurse").asText()).isEqualTo("2026-12-15");
        assertThat(fila.get("estado").asText()).isEqualTo("REGISTRADA");
        assertThat(fila.size()).isEqualTo(8);
    }

    @Test
    void bandejaVaciaEsUnaListaVacia() throws Exception {
        assertThat(idsEnBandeja(token(bruno()))).isEmpty();
    }
}
