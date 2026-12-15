import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import type { Observable } from 'rxjs';

/** Respuesta de GET /api/v1/token-virtual (spec HU-10). */
export interface CodigoTotp {
  codigo: string;
  segundosRestantes: number;
}

@Injectable({ providedIn: 'root' })
export class TokenVirtualService {
  private readonly http = inject(HttpClient);

  actual(): Observable<CodigoTotp> {
    return this.http.get<CodigoTotp>('/api/v1/token-virtual');
  }
}
