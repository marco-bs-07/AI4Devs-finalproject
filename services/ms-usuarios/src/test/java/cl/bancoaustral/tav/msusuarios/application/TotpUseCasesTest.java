package cl.bancoaustral.tav.msusuarios.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msusuarios.domain.Totp;
import cl.bancoaustral.tav.msusuarios.domain.TotpNoConfiguradoException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class TotpUseCasesTest {

    static final byte[] SEMILLA = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    static final Instant AHORA = Instant.ofEpochSecond(1111111111);
    static final Clock RELOJ = Clock.fixed(AHORA, ZoneId.of("America/Santiago"));
    static final long PASO = Totp.paso(AHORA);

    final UUID carla = UUID.randomUUID();
    final TotpFakes.CifradoFalso cifrado = new TotpFakes.CifradoFalso();
    final TotpFakes.RepositorioEnMemoria repo = new TotpFakes.RepositorioEnMemoria();

    void conSemilla(UUID id) {
        repo.activos.add(id);
        repo.semillas.put(id, cifrado.cifrar(SEMILLA, id));
    }

    @Nested
    class CodigoActual {
        final CodigoActualUseCase casoDeUso = new CodigoActualUseCase(repo, cifrado, RELOJ);

        @Test
        void devuelveElCodigoVigenteYSusSegundos() {
            conSemilla(carla);

            var codigo = casoDeUso.ejecutar(carla);

            assertThat(codigo.codigo()).isEqualTo("050471");
            assertThat(codigo.segundosRestantes()).isEqualTo(29);
        }

        @Test
        void noConsumeElCodigo() {
            conSemilla(carla);

            casoDeUso.ejecutar(carla);

            assertThat(repo.ultimoPaso).doesNotContainKey(carla);
        }

        @Test
        void sinSemillaInexistenteOInactivoEsNoConfigurado() {
            repo.activos.add(carla);
            assertThatThrownBy(() -> casoDeUso.ejecutar(carla)).isInstanceOf(TotpNoConfiguradoException.class);
            assertThatThrownBy(() -> casoDeUso.ejecutar(UUID.randomUUID()))
                    .isInstanceOf(TotpNoConfiguradoException.class);
        }

        @Test
        void semillaIlegibleEsNoConfigurado() {
            repo.activos.add(carla);
            repo.semillas.put(carla, cifrado.cifrar(SEMILLA, UUID.randomUUID()));

            assertThatThrownBy(() -> casoDeUso.ejecutar(carla)).isInstanceOf(TotpNoConfiguradoException.class);
        }
    }

    @Nested
    class Validar {
        final ValidarTotpUseCase casoDeUso = new ValidarTotpUseCase(repo, cifrado, RELOJ);

        @Test
        void codigoVigenteEsValidoYSeConsume() {
            conSemilla(carla);

            assertThat(casoDeUso.ejecutar(carla, "050471")).isTrue();
            assertThat(repo.ultimoPaso).containsEntry(carla, PASO);
        }

        @Test
        void elMismoCodigoDosVecesSoloValeLaPrimera() {
            conSemilla(carla);

            assertThat(casoDeUso.ejecutar(carla, "050471")).isTrue();
            assertThat(casoDeUso.ejecutar(carla, "050471")).isFalse();
        }

        @Test
        void trasUsarElSiguientePasoElAnteriorYaNoVale() {
            conSemilla(carla);
            String anterior = Totp.codigo(SEMILLA, PASO - 1);
            String siguiente = Totp.codigo(SEMILLA, PASO + 1);

            assertThat(casoDeUso.ejecutar(carla, siguiente)).isTrue();
            assertThat(casoDeUso.ejecutar(carla, anterior)).isFalse();
        }

        @Test
        void codigoIncorrectoNoEsValidoNiConsume() {
            conSemilla(carla);

            assertThat(casoDeUso.ejecutar(carla, "000000")).isFalse();
            assertThat(repo.ultimoPaso).doesNotContainKey(carla);
        }

        @Test
        void siOtraValidacionGanoLaCarreraNoEsValido() {
            conSemilla(carla);
            var carrera = new TotpFakes.RepositorioEnMemoria() {
                @Override
                public boolean registrarPaso(UUID usuarioId, long paso) {
                    return false;
                }
            };
            carrera.activos.add(carla);
            carrera.semillas.put(carla, repo.semillas.get(carla));

            assertThat(new ValidarTotpUseCase(carrera, cifrado, RELOJ).ejecutar(carla, "050471")).isFalse();
        }

        @Test
        void sinSemillaInexistenteOIlegibleEsInvalido() {
            repo.activos.add(carla);
            assertThat(casoDeUso.ejecutar(carla, "050471")).isFalse();
            assertThat(casoDeUso.ejecutar(UUID.randomUUID(), "050471")).isFalse();

            repo.semillas.put(carla, cifrado.cifrar(SEMILLA, UUID.randomUUID()));
            assertThat(casoDeUso.ejecutar(carla, "050471")).isFalse();
        }
    }

    @Nested
    class Aprovisionar {
        final byte[] nueva = "semilla-nueva-20-byt".getBytes(StandardCharsets.US_ASCII);
        final AprovisionarSemillasUseCase casoDeUso = new AprovisionarSemillasUseCase(repo, cifrado, () -> nueva);

        @Test
        void generaSemillaParaApoderadosSinSemilla() {
            repo.activos.add(carla);
            repo.apoderados.add(carla);

            assertThat(casoDeUso.ejecutar()).isEqualTo(1);
            assertThat(cifrado.descifrar(repo.semillas.get(carla), carla)).isEqualTo(nueva);
        }

        @Test
        void conservaLasSemillasUtilizables() {
            conSemilla(carla);
            repo.apoderados.add(carla);

            assertThat(casoDeUso.ejecutar()).isZero();
            assertThat(cifrado.descifrar(repo.semillas.get(carla), carla)).isEqualTo(SEMILLA);
        }

        @Test
        void regeneraLasSemillasIlegibles() {
            repo.activos.add(carla);
            repo.apoderados.add(carla);
            repo.semillas.put(carla, cifrado.cifrar(SEMILLA, UUID.randomUUID()));
            repo.ultimoPaso.put(carla, 99L);

            assertThat(casoDeUso.ejecutar()).isEqualTo(1);
            assertThat(cifrado.descifrar(repo.semillas.get(carla), carla)).isEqualTo(nueva);
            assertThat(repo.ultimoPaso).doesNotContainKey(carla);
        }

        @Test
        void soloTocaALosCandidatos() {
            UUID ana = UUID.randomUUID();
            repo.activos.add(ana);

            assertThat(casoDeUso.ejecutar()).isZero();
            assertThat(repo.guardados).isEmpty();
        }
    }
}
