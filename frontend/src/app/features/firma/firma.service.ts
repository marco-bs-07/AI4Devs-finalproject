import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Observable } from 'rxjs';
import type { OperacionPorFirmar, RespuestaLoteFirma } from './firma.model';

/** Bandeja y firma en lote vía el BFF (spec HU-04). */
@Injectable({ providedIn: 'root' })
export class FirmaService {
  private readonly http = inject(HttpClient);

  bandeja(): Observable<OperacionPorFirmar[]> {
    return this.http.get<OperacionPorFirmar[]>('/api/v1/operaciones/bandeja-firma');
  }

  firmar(operacionIds: string[], codigoTotp: string): Observable<RespuestaLoteFirma> {
    return this.http.post<RespuestaLoteFirma>('/api/v1/operaciones/firmas', {
      operacionIds,
      codigoTotp,
    });
  }
}
