package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.domain.ErrorDeCampo;
import cl.bancoaustral.tav.msoperaciones.domain.SolicitudInvalidaException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ValidadorRegistroTest {

    static final LocalDate HOY = LocalDate.of(2026, 12, 14);

    static SolicitudRegistro valida() {
        return new SolicitudRegistro("0011223344", "76543210-3", "Servicios Andes SpA", "102", "987654321",
                120_000_000L, "2026-12-15", "Pago proveedor", List.of());
    }

    static SolicitudRegistro con(String campo, Object valor) {
        var s = valida();
        return new SolicitudRegistro(
                campo.equals("cuentaCargo") ? (String) valor : s.cuentaCargo(),
                campo.equals("rutBeneficiario") ? (String) valor : s.rutBeneficiario(),
                campo.equals("nombreBeneficiario") ? (String) valor : s.nombreBeneficiario(),
                campo.equals("bancoAbonoCodigo") ? (String) valor : s.bancoAbonoCodigo(),
                campo.equals("cuentaAbono") ? (String) valor : s.cuentaAbono(),
                campo.equals("monto") ? (Long) valor : s.monto(),
                campo.equals("fechaCurse") ? (String) valor : s.fechaCurse(),
                campo.equals("glosa") ? (String) valor : s.glosa(),
                List.of());
    }

    static List<ErrorDeCampo> errores(SolicitudRegistro s) {
        try {
            ValidadorRegistro.validar(s, HOY);
            return List.of();
        } catch (SolicitudInvalidaException e) {
            return e.errores();
        }
    }

    @Test
    void solicitudValidaEntregaLosCamposTipados() {
        var c = ValidadorRegistro.validar(valida(), HOY);

        assertThat(c.rutBeneficiario().valor()).isEqualTo("76543210-3");
        assertThat(c.monto().valor()).isEqualTo(120_000_000L);
        assertThat(c.fechaCurse().valor()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(c.glosa()).isEqualTo("Pago proveedor");
    }

    @ParameterizedTest(name = "{0}={1} → {2}")
    @CsvSource(nullValues = "NULO", value = {
        "cuentaCargo, NULO, OBLIGATORIO", "cuentaCargo, '', OBLIGATORIO", "cuentaCargo, 12a4, VALOR_INVALIDO",
        "cuentaCargo, 123456789012345678901, VALOR_INVALIDO", "cuentaCargo, ' 0011223344', VALOR_INVALIDO",
        "rutBeneficiario, NULO, OBLIGATORIO", "rutBeneficiario, '  ', OBLIGATORIO",
        "rutBeneficiario, 76.543.210-9, RUT_INVALIDO", "rutBeneficiario, 76543210-9, RUT_INVALIDO",
        "rutBeneficiario, 76543210, RUT_INVALIDO", "rutBeneficiario, abc, RUT_INVALIDO",
        "nombreBeneficiario, NULO, OBLIGATORIO", "nombreBeneficiario, '   ', OBLIGATORIO",
        "nombreBeneficiario, ' A ', LONGITUD_INVALIDA",
        "bancoAbonoCodigo, NULO, OBLIGATORIO", "bancoAbonoCodigo, 12, VALOR_INVALIDO",
        "bancoAbonoCodigo, 1023, VALOR_INVALIDO", "bancoAbonoCodigo, abc, VALOR_INVALIDO",
        "cuentaAbono, NULO, OBLIGATORIO", "cuentaAbono, 98-76, VALOR_INVALIDO",
        "fechaCurse, NULO, OBLIGATORIO", "fechaCurse, 2026-02-30, VALOR_INVALIDO",
        "fechaCurse, 2026-12-15T10:00, VALOR_INVALIDO", "fechaCurse, 15-12-2026, VALOR_INVALIDO",
        "fechaCurse, 2026-12-13, FECHA_FUERA_RANGO", "fechaCurse, 2026-12-30, FECHA_FUERA_RANGO"})
    void cadaCampoTieneSuCodigo(String campo, String valor, String codigo) {
        assertThat(errores(con(campo, valor))).containsExactly(new ErrorDeCampo(campo, codigo));
    }

    @Test
    void montoValidaMinimoMaximoYObligatorio() {
        assertThat(errores(con("monto", 0L))).containsExactly(new ErrorDeCampo("monto", "MONTO_INVALIDO"));
        assertThat(errores(con("monto", -1L))).containsExactly(new ErrorDeCampo("monto", "MONTO_INVALIDO"));
        assertThat(errores(con("monto", 1_000_000_000_000_000L)))
                .containsExactly(new ErrorDeCampo("monto", "MONTO_INVALIDO"));
        assertThat(errores(con("monto", null))).containsExactly(new ErrorDeCampo("monto", "OBLIGATORIO"));
        assertThat(errores(con("monto", 1L))).isEmpty();
        assertThat(errores(con("monto", 999_999_999_999_999L))).isEmpty();
        assertThat(errores(con("monto", 5_000_000_000L))).as("sin tope por poderes").isEmpty();
    }

    @Test
    void bordesDeNombreYGlosa() {
        assertThat(errores(con("nombreBeneficiario", "AB"))).isEmpty();
        assertThat(errores(con("nombreBeneficiario", "A".repeat(120)))).isEmpty();
        assertThat(errores(con("nombreBeneficiario", "A".repeat(121))))
                .containsExactly(new ErrorDeCampo("nombreBeneficiario", "LONGITUD_INVALIDA"));
        assertThat(errores(con("glosa", "G".repeat(100)))).isEmpty();
        assertThat(errores(con("glosa", "G".repeat(101)))).containsExactly(new ErrorDeCampo("glosa", "LONGITUD_INVALIDA"));
        assertThat(errores(con("cuentaCargo", "1"))).isEmpty();
        assertThat(errores(con("cuentaCargo", "1".repeat(20)))).isEmpty();
    }

    @Test
    void caracteresDeControlEnNombreOGlosaSonValorInvalido() {
        assertThat(errores(con("nombreBeneficiario", "Servicios\u0000Andes")))
                .containsExactly(new ErrorDeCampo("nombreBeneficiario", "VALOR_INVALIDO"));
        assertThat(errores(con("nombreBeneficiario", "Servicios\nAndes")))
                .containsExactly(new ErrorDeCampo("nombreBeneficiario", "VALOR_INVALIDO"));
        assertThat(errores(con("glosa", "Pago\tproveedor")))
                .containsExactly(new ErrorDeCampo("glosa", "VALOR_INVALIDO"));
        assertThat(errores(con("nombreBeneficiario", "Ñuñoa & Cía. Ltda."))).isEmpty();
    }

    @Test
    void normalizaNombreGlosaYRut() {
        var c = ValidadorRegistro.validar(new SolicitudRegistro("0011223344", "10000013-k", "  Servicios Andes  ",
                "102", "987654321", 1L, "2026-12-14", "   ", List.of()), HOY);

        assertThat(c.nombreBeneficiario()).isEqualTo("Servicios Andes");
        assertThat(c.glosa()).isNull();
        assertThat(c.rutBeneficiario().valor()).isEqualTo("10000013-K");
        assertThat(ValidadorRegistro.validar(con("glosa", ""), HOY).glosa()).isNull();
    }

    @Test
    void reuneTodosLosErroresJuntos() {
        var s = new SolicitudRegistro(null, "76543210-9", "", "1", "x", 0L, "2027-01-30", null, List.of());

        assertThatThrownBy(() -> ValidadorRegistro.validar(s, HOY))
                .isInstanceOf(SolicitudInvalidaException.class)
                .extracting(e -> ((SolicitudInvalidaException) e).errores())
                .asList()
                .containsExactly(
                        new ErrorDeCampo("cuentaCargo", "OBLIGATORIO"),
                        new ErrorDeCampo("rutBeneficiario", "RUT_INVALIDO"),
                        new ErrorDeCampo("nombreBeneficiario", "OBLIGATORIO"),
                        new ErrorDeCampo("bancoAbonoCodigo", "VALOR_INVALIDO"),
                        new ErrorDeCampo("cuentaAbono", "VALOR_INVALIDO"),
                        new ErrorDeCampo("monto", "MONTO_INVALIDO"),
                        new ErrorDeCampo("fechaCurse", "FECHA_FUERA_RANGO"));
    }

    @Test
    void losErroresDeTipoSeInformanUnaSolaVez() {
        var s = new SolicitudRegistro("0011223344", "76543210-3", "Servicios Andes", "102", "987654321", null,
                "2026-12-15", null, List.of(new ErrorDeCampo("monto", "MONTO_INVALIDO")));

        assertThat(errores(s)).containsExactly(new ErrorDeCampo("monto", "MONTO_INVALIDO"));
    }
}
