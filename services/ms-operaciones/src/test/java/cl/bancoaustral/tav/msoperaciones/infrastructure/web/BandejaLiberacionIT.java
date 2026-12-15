package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * GET /operaciones/bandeja-liberacion (spec HU-05: T12, B1–B9): FIRMADAS no vencidas con SIN_CARGO de la empresa
 * activa, aviso de corte de las 16:00 y saldos de todas las cuentas de la empresa (null si el core no responde).
 */
class BandejaLiberacionIT extends BaseOperacionesIT {

    @Autowired ObjectMapper json;

    private JsonNode bandeja(ContextoUsuario quien) throws Exception {
        ResponseEntity<String> r = bandejaLiberacion(token(quien));
        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(r.getBody());
    }

    private static List<String> ids(JsonNode b) {
        List<String> ids = new ArrayList<>();
        b.get("operaciones").forEach(o -> ids.add(o.get("id").asText()));
        return ids;
    }

    private void cuentas(ResponseDefinitionBuilder respuesta) {
        SERVICIOS.stubFor(get(urlEqualTo("/cuentas?rutTitular=76123456-0")).willReturn(respuesta));
    }

    @Test
    void b1B9SoloMuestraFirmadasSinCargoNoVencidasDeLaEmpresaActiva() throws Exception {
        UUID hoy = firmada("0011223344", 30_000_000L, HOY);
        UUID futura = firmada("0011223345", 10_000_000L, HOY.plusDays(2));
        UUID vencida = firmada("0011223344", 1L, HOY.minusDays(1));
        UUID enProceso = firmada("0011223344", 2L, HOY);
        jdbc.update("update operacion set estado_cargo = 'EN_PROCESO' where id = ?", enProceso);
        UUID liberada = firmada("0011223344", 3L, HOY);
        jdbc.update("update operacion set estado = 'LIBERADA', estado_cargo = 'PENDIENTE' where id = ?", liberada);
        operacion(LOS_ROBLES, 4L, "REGISTRADA", HOY);
        operacion(LOS_ROBLES, 5L, "FIRMA_PARCIAL", HOY);
        operacion(PACIFICO, 6L, "FIRMADA", HOY);

        JsonNode b = bandeja(ana());

        assertThat(ids(b)).containsExactly(hoy.toString(), futura.toString());
        assertThat(ids(b)).doesNotContain(vencida.toString(), enProceso.toString(), liberada.toString());
        JsonNode fila = b.at("/operaciones/0");
        assertThat(fila.get("numero").asLong()).isGreaterThanOrEqualTo(1000L);
        assertThat(fila.get("cuentaCargo").asText()).isEqualTo("0011223344");
        assertThat(fila.get("nombreBeneficiario").asText()).isEqualTo("Servicios Andes SpA");
        assertThat(fila.get("bancoAbonoNombre").asText()).isEqualTo("Banco Cordillera");
        assertThat(fila.get("monto").asLong()).isEqualTo(30_000_000L);
        assertThat(fila.get("fechaCurse").asText()).isEqualTo(HOY.toString());
        assertThat(fila.get("liberableAhora").asBoolean()).isTrue();
        assertThat(b.get("corteHorario").asBoolean()).isFalse();
    }

    @Test
    void b2OrdenaPorFechaDeCurseYNumero() throws Exception {
        UUID pasadoManana = firmada("0011223344", 1L, HOY.plusDays(2));
        UUID hoy1 = firmada("0011223344", 2L, HOY);
        UUID hoy2 = firmada("0011223344", 3L, HOY);

        assertThat(ids(bandeja(carla()))).containsExactly(hoy1.toString(), hoy2.toString(), pasadoManana.toString());
    }

    @Test
    void b7B6IncluyeLosSaldosDeTodasLasCuentasConSuBloqueoPidiendolasConElRutDeLaEmpresa() throws Exception {
        JsonNode saldos = bandeja(ana()).get("saldos");

        assertThat(saldos).hasSize(4);
        assertThat(saldos.findValuesAsText("cuenta"))
                .containsExactly("0011223344", "0011223345", "0011223346", "0011223347");
        assertThat(saldos.get(0).get("saldo").asLong()).isEqualTo(2_000_000_000L);
        assertThat(saldos.get(1).get("saldo").asLong()).isEqualTo(1_000_000L);
        assertThat(saldos.get(2).get("bloqueada").asBoolean()).isTrue();
        assertThat(saldos.get(3).get("bloqueada").asBoolean()).isFalse();
        SERVICIOS.verify(getRequestedFor(urlEqualTo("/cuentas?rutTitular=76123456-0")));
    }

    @Test
    void b3SinCuentasLosSaldosSonUnaListaVacia() throws Exception {
        cuentas(okJson("[]"));

        JsonNode saldos = bandeja(ana()).get("saldos");

        assertThat(saldos.isArray()).isTrue();
        assertThat(saldos).isEmpty();
    }

    @Test
    void b4B5ConElCoreCaidoOLentoLaBandejaSeMuestraConSaldosNull() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        for (var respuesta : List.of(aResponse().withStatus(500),
                okJson("[{\"numero\":\"0011223344\",\"moneda\":\"CLP\",\"saldo\":1,\"estado\":\"ACTIVA\"}]")
                        .withFixedDelay(1_500),
                okJson("[{\"numero\":\"0011223344\",\"saldo\":1.5,\"estado\":\"ACTIVA\"}]"))) {
            cuentas(respuesta);

            JsonNode b = bandeja(ana());

            assertThat(b.get("saldos").isNull()).as(respuesta.build().toString()).isTrue();
            assertThat(ids(b)).containsExactly(op.toString());
        }
    }

    @Test
    void b8DesdeLas16LasDeHoyNoSonLiberablesYLasFuturasSi() throws Exception {
        UUID hoy = firmada("0011223344", 30_000_000L, HOY);
        UUID futura = firmada("0011223344", 10_000_000L, HOY.plusDays(1));

        reloj.fijar(LocalDateTime.of(2026, 12, 14, 15, 59, 59));
        JsonNode antes = bandeja(ana());
        assertThat(antes.get("corteHorario").asBoolean()).isFalse();
        assertThat(antes.findValues("liberableAhora")).extracting(JsonNode::asBoolean).containsExactly(true, true);

        reloj.fijar(LocalDateTime.of(2026, 12, 14, 16, 0));
        JsonNode despues = bandeja(ana());
        assertThat(despues.get("corteHorario").asBoolean()).isTrue();
        assertThat(ids(despues)).containsExactly(hoy.toString(), futura.toString());
        assertThat(despues.findValues("liberableAhora")).extracting(JsonNode::asBoolean)
                .containsExactly(false, true);
    }

    @Test
    void sinLiberarOSinEmpresaActivaEs403() throws Exception {
        for (ContextoUsuario c : List.of(bruno(), diego(),
                new ContextoUsuario(ANA, "12345678-5", null, null, null, java.util.Set.of("LIBERAR")))) {
            ResponseEntity<String> r = bandejaLiberacion(token(c));
            assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(bandejaLiberacion(null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
