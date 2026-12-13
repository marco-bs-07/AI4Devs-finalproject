import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of } from 'rxjs';

export type EstadoServicio = 'UP' | 'DOWN';

export interface SaludPortal {
  estado: 'UP' | 'DEGRADADO' | 'SIN_CONEXION';
  servicios: Record<string, EstadoServicio>;
}

/** Consulta el estado agregado de la plataforma a través del BFF (GET /api/v1/salud). */
@Injectable({ providedIn: 'root' })
export class SaludService {
  private readonly http = inject(HttpClient);

  consultar(): Observable<SaludPortal> {
    return this.http.get<SaludPortal>('/api/v1/salud').pipe(
      catchError((error: HttpErrorResponse) =>
        // 503 = algún servicio caído: el cuerpo trae el detalle
        of(
          error.status === 503 && error.error?.servicios
            ? (error.error as SaludPortal)
            : { estado: 'SIN_CONEXION' as const, servicios: {} },
        ),
      ),
    );
  }
}
