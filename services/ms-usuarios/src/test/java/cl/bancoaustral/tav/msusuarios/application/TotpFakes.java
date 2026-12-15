package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dobles de prueba de los puertos TOTP. */
final class TotpFakes {

    private TotpFakes() {}

    /** "Cifra" anteponiendo el usuario: descifrar con otro usuario o con datos que no empiezan así falla. */
    static final class CifradoFalso implements CifradoPort {
        @Override
        public byte[] cifrar(byte[] claro, UUID usuarioId) {
            byte[] prefijo = prefijo(usuarioId);
            byte[] r = Arrays.copyOf(prefijo, prefijo.length + claro.length);
            System.arraycopy(claro, 0, r, prefijo.length, claro.length);
            return r;
        }

        @Override
        public byte[] descifrar(byte[] cifrado, UUID usuarioId) {
            byte[] prefijo = prefijo(usuarioId);
            if (cifrado.length < prefijo.length
                    || !Arrays.equals(Arrays.copyOf(cifrado, prefijo.length), prefijo)) {
                throw new SemillaIlegibleException();
            }
            return Arrays.copyOfRange(cifrado, prefijo.length, cifrado.length);
        }

        private static byte[] prefijo(UUID usuarioId) {
            return (usuarioId + ":").getBytes(StandardCharsets.US_ASCII);
        }
    }

    static class RepositorioEnMemoria implements SemillaTotpRepositoryPort {
        final Map<UUID, byte[]> semillas = new HashMap<>();
        final Map<UUID, Long> ultimoPaso = new HashMap<>();
        final Set<UUID> activos = new java.util.HashSet<>();
        final List<UUID> apoderados = new ArrayList<>();
        final List<UUID> guardados = new ArrayList<>();

        @Override
        public Optional<EstadoTotp> estado(UUID usuarioId) {
            if (!activos.contains(usuarioId)) {
                return Optional.empty();
            }
            return Optional.of(new EstadoTotp(semillas.get(usuarioId), ultimoPaso.get(usuarioId)));
        }

        @Override
        public void guardarSemilla(UUID usuarioId, byte[] semillaCifrada) {
            semillas.put(usuarioId, semillaCifrada);
            ultimoPaso.remove(usuarioId);
            guardados.add(usuarioId);
        }

        @Override
        public boolean registrarPaso(UUID usuarioId, long paso) {
            Long ultimo = ultimoPaso.get(usuarioId);
            if (ultimo != null && ultimo >= paso) {
                return false;
            }
            ultimoPaso.put(usuarioId, paso);
            return true;
        }

        @Override
        public List<EstadoTotp.DeUsuario> candidatosATokenVirtual() {
            return apoderados.stream()
                    .filter(activos::contains)
                    .map(id -> new EstadoTotp.DeUsuario(id, semillas.get(id)))
                    .toList();
        }
    }
}
