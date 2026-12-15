import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Observable } from 'rxjs';
import type { BandejaLiberacion, RespuestaLoteLiberacion } from './liberacion.model';

/** Bandeja y liberación en lote vía el BFF (spec HU-05). Sin clave dinámica (RN-15). */
@Injectable({ providedIn: 'root' })
export class LiberacionService {
  private readonly http = inject(HttpClient);

  bandeja(): Observable<BandejaLiberacion> {
    return this.http.get<BandejaLiberacion>('/api/v1/operaciones/bandeja-liberacion');
  }

  liberar(operacionIds: string[]): Observable<RespuestaLoteLiberacion> {
    return this.http.post<RespuestaLoteLiberacion>('/api/v1/operaciones/liberaciones', {
      operacionIds,
    });
  }
}
