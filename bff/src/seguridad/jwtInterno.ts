import jwt from 'jsonwebtoken';
import { segundos, type Reloj } from '../domain/reloj';

/** JWT interno BFF → microservicios (ADR-0003): HS256, iss=tav-bff, aud=tav-servicios, 60 s. */
export const EMISOR_INTERNO = 'tav-bff';
export const AUDIENCIA_INTERNA = 'tav-servicios';
const VIGENCIA_S = 60;

export interface ContextoInterno {
  usuarioId: string;
  rut: string;
  empresaId?: string;
  /** RUT de la empresa activa (HU-03): ms-operaciones lo usa para RN-02 y para rut_empresa. */
  empresaRut?: string;
  tipo?: string;
  funcionalidades?: string[];
}

export interface FirmadorJwtInterno {
  /** Token de servicio (sub=bff, sin usuario): solo para POST /usuarios/autenticar. */
  deServicio(): string;
  deUsuario(contexto: ContextoInterno): string;
}

export function crearFirmadorJwtInterno(secreto: string, reloj: Reloj): FirmadorJwtInterno {
  const firmar = (sub: string, extra: Record<string, unknown>) => {
    const iat = segundos(reloj);
    return jwt.sign(
      { ...extra, iss: EMISOR_INTERNO, aud: AUDIENCIA_INTERNA, sub, iat, exp: iat + VIGENCIA_S },
      secreto,
      { algorithm: 'HS256' },
    );
  };
  return {
    deServicio: () => firmar('bff', {}),
    deUsuario: (c) =>
      firmar(c.usuarioId, {
        rut: c.rut,
        funcionalidades: c.funcionalidades ?? [],
        ...(c.empresaId ? { empresaId: c.empresaId } : {}),
        ...(c.empresaRut ? { empresaRut: c.empresaRut } : {}),
        ...(c.tipo ? { tipo: c.tipo } : {}),
      }),
  };
}
