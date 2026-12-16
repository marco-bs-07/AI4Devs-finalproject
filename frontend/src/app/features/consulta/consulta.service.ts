import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Observable } from 'rxjs';
import type {
  FiltroConsulta,
  OperacionAnulada,
  OperacionDetalle,
  PaginaOperaciones,
} from './consulta.model';

/** Listado, detalle (spec HU-06) y anulación (spec HU-07) de operaciones vía el BFF. */
@Injectable({ providedIn: 'root' })
export class ConsultaService {
  private readonly http = inject(HttpClient);

  listar(filtro: FiltroConsulta): Observable<PaginaOperaciones> {
    let params = new HttpParams();
    for (const [clave, valor] of Object.entries(filtro)) {
      if (valor !== undefined && valor !== null && valor !== '')
        params = params.set(clave, String(valor));
    }
    return this.http.get<PaginaOperaciones>('/api/v1/operaciones', { params });
  }

  detalle(id: string): Observable<OperacionDetalle> {
    return this.http.get<OperacionDetalle>(`/api/v1/operaciones/${encodeURIComponent(id)}`);
  }

  /** HU-07: sin cuerpo. */
  anular(id: string): Observable<OperacionAnulada> {
    return this.http.post<OperacionAnulada>(
      `/api/v1/operaciones/${encodeURIComponent(id)}/anulacion`,
      null,
    );
  }
}
