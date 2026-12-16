import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Observable } from 'rxjs';
import type { FiltroConsulta, OperacionDetalle, PaginaOperaciones } from './consulta.model';

/** Listado y detalle de operaciones vía el BFF (spec HU-06). */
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
}
