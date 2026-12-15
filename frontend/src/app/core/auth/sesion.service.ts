import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, firstValueFrom, tap } from 'rxjs';
import type { Funcionalidad, Sesion } from './sesion.model';

/**
 * Estado de la sesión en el frontend. La sesión real es la cookie httpOnly (el token nunca llega a
 * JavaScript); aquí solo se guardan los datos que devuelve el BFF.
 */
@Injectable({ providedIn: 'root' })
export class SesionService {
  private readonly http = inject(HttpClient);
  private readonly estado = signal<Sesion | null>(null);

  readonly sesion = this.estado.asReadonly();
  readonly autenticado = computed(() => this.estado() !== null);
  /** APODERADO en la empresa activa (HU-10: token virtual; RN-08: firma). */
  readonly esApoderado = computed(() => this.estado()?.empresaActiva.tipo === 'APODERADO');

  /** Al arrancar la app: recupera la sesión vigente, si la hay (401 → sin sesión). */
  async cargar(): Promise<void> {
    try {
      this.estado.set(await firstValueFrom(this.http.get<Sesion>('/api/v1/sesion')));
    } catch {
      this.estado.set(null);
    }
  }

  login(rut: string, password: string): Observable<Sesion> {
    return this.http
      .post<Sesion>('/api/v1/auth/login', { rut, password })
      .pipe(tap((s) => this.estado.set(s)));
  }

  async logout(): Promise<void> {
    try {
      await firstValueFrom(this.http.post('/api/v1/auth/logout', {}));
    } finally {
      this.limpiar();
    }
  }

  limpiar(): void {
    this.estado.set(null);
  }

  tieneFuncionalidad(funcionalidad: Funcionalidad): boolean {
    return this.estado()?.empresaActiva.funcionalidades.includes(funcionalidad) ?? false;
  }
}
