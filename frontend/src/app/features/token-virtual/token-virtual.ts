import { DOCUMENT } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import type { Subscription } from 'rxjs';
import { TokenVirtualService } from './token-virtual.service';

type Estado = 'cargando' | 'vigente' | 'no-disponible' | 'error' | 'detenido';

export const PERIODO_SEGUNDOS = 30;

/** "081804" → "081 804". */
export const agrupar = (codigo: string): string => `${codigo.slice(0, 3)} ${codigo.slice(3)}`;

/**
 * Token virtual de la demo (HU-10): la clave dinámica vigente del propio apoderado y su cuenta regresiva.
 * Los segundos se calculan contra un instante límite (no descontando ticks), así que no se desfasan; al
 * llegar a 0 se vuelve a pedir el código, sin dos peticiones a la vez.
 */
@Component({
  selector: 'app-token-virtual',
  imports: [MatButtonModule, MatProgressBarModule],
  templateUrl: './token-virtual.html',
  styleUrl: './token-virtual.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TokenVirtual {
  private readonly servicio = inject(TokenVirtualService);
  private readonly documento = inject(DOCUMENT);

  protected readonly estado = signal<Estado>('cargando');
  private readonly codigo = signal<string | null>(null);
  private readonly limite = signal(0);
  private readonly ahora = signal(Date.now());
  private enCurso: Subscription | null = null;

  protected readonly codigoAgrupado = computed(() => {
    const c = this.codigo();
    return c ? agrupar(c) : '';
  });
  protected readonly segundos = computed(() =>
    Math.max(0, Math.ceil((this.limite() - this.ahora()) / 1000)),
  );
  protected readonly progreso = computed(() => (this.segundos() / PERIODO_SEGUNDOS) * 100);

  constructor() {
    const intervalo = setInterval(() => this.tic(), 1000);
    const alVolver = () => {
      // 'no-disponible' y 'detenido' son definitivos; tras un error transitorio sí se reintenta
      const estado = this.estado();
      if (
        this.documento.visibilityState === 'visible' &&
        (estado === 'vigente' || estado === 'error')
      ) {
        this.pedir();
      }
    };
    this.documento.addEventListener('visibilitychange', alVolver);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(intervalo);
      this.documento.removeEventListener('visibilitychange', alVolver);
      this.enCurso?.unsubscribe();
    });
    this.pedir();
  }

  protected reintentar(): void {
    this.estado.set('cargando');
    this.pedir();
  }

  private tic(): void {
    this.ahora.set(Date.now());
    if (this.estado() === 'vigente' && this.segundos() === 0) {
      this.pedir();
    }
  }

  private pedir(): void {
    if (this.enCurso && !this.enCurso.closed) return;
    this.enCurso = this.servicio.actual().subscribe({
      next: ({ codigo, segundosRestantes }) => {
        const ahora = Date.now();
        this.codigo.set(codigo);
        this.ahora.set(ahora);
        this.limite.set(ahora + segundosRestantes * 1000);
        this.estado.set('vigente');
      },
      error: (error: unknown) => {
        const status = error instanceof HttpErrorResponse ? error.status : 0;
        // 401: el interceptor lleva a /login; aquí solo se deja de pedir
        this.estado.set(status === 401 ? 'detenido' : status === 404 ? 'no-disponible' : 'error');
        this.codigo.set(null);
      },
    });
  }
}
