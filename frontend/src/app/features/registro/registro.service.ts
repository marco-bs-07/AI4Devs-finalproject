import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { type Observable, forkJoin } from 'rxjs';
import type {
  BancoCatalogo,
  CalendarioCatalogo,
  Catalogos,
  CuentaCatalogo,
  OperacionRegistrada,
  RegistroOperacionRequest,
} from './registro.model';

/** Catálogos y registro de operaciones vía el BFF (única puerta de entrada). */
@Injectable({ providedIn: 'root' })
export class RegistroService {
  private readonly http = inject(HttpClient);

  catalogos(): Observable<Catalogos> {
    return forkJoin({
      cuentas: this.http.get<CuentaCatalogo[]>('/api/v1/catalogos/cuentas'),
      bancos: this.http.get<BancoCatalogo[]>('/api/v1/catalogos/bancos', {
        params: { servicio: 'LBTR' },
      }),
      calendario: this.http.get<CalendarioCatalogo>('/api/v1/catalogos/feriados'),
    });
  }

  /** Solo el calendario: se vuelve a pedir tras un CORTE_HORARIO (cambió fechaMinimaCurse). */
  calendario(): Observable<CalendarioCatalogo> {
    return this.http.get<CalendarioCatalogo>('/api/v1/catalogos/feriados');
  }

  registrar(solicitud: RegistroOperacionRequest): Observable<OperacionRegistrada> {
    return this.http.post<OperacionRegistrada>('/api/v1/operaciones', solicitud);
  }
}
