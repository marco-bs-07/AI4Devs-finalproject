import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Subject, catchError, map, merge, of, switchMap, tap } from 'rxjs';
import { formatearRut } from '../../shared/pipes/rut.pipe';
import { formatearFecha, formatearMonto } from '../firma/bandeja-firma';
import type { OperacionDetalle, UsuarioRef } from './consulta.model';
import { ConsultaService } from './consulta.service';
import {
  formatearFechaHora,
  nombreEstado,
  nombreEstadoCargo,
  nombreEvento,
  nombreMotivo,
} from './etiquetas';

/** "Carla Apoderada (15.975.346-8)"; sin nombre (ms-usuarios caído), el RUT o "Usuario no disponible". */
export function describirUsuario(u: UsuarioRef | null): string {
  if (!u) return 'Proceso automático';
  const rut = u.rut ? formatearRut(u.rut) : null;
  if (u.nombre) return rut ? `${u.nombre} (${rut})` : u.nombre;
  return rut ?? 'Usuario no disponible';
}

type Estado = 'cargando' | 'lista' | 'no-encontrada' | 'error';

/**
 * Detalle de una operación (HU-06): datos, estado del cargo, firmas (quién, cuándo y con qué grupo), liberación e
 * historial completo (decisión D3), con el nombre y el RUT de cada usuario (D2). Cuentas completas (D4).
 */
@Component({
  selector: 'app-detalle-operacion',
  imports: [RouterLink, MatButtonModule],
  templateUrl: './detalle-operacion.html',
  styleUrl: './detalle-operacion.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DetalleOperacion {
  private readonly servicio = inject(ConsultaService);

  /** :id de la ruta (withComponentInputBinding). */
  readonly id = input.required<string>();

  protected readonly estado = signal<Estado>('cargando');
  protected readonly operacion = signal<OperacionDetalle | null>(null);
  /** Filtros del listado de origen, para que "volver" los conserve. */
  protected readonly filtrosListado = filtrosDelHistorial();

  protected readonly formatearMonto = formatearMonto;
  protected readonly formatearFecha = formatearFecha;
  protected readonly formatearFechaHora = formatearFechaHora;
  protected readonly formatearRut = formatearRut;
  protected readonly nombreEstado = nombreEstado;
  protected readonly nombreEstadoCargo = nombreEstadoCargo;
  protected readonly nombreEvento = nombreEvento;
  protected readonly nombreMotivo = nombreMotivo;
  protected readonly usuario = describirUsuario;

  /** Reintento: vuelve a pedir el mismo id por el mismo camino que la carga inicial (mismo manejo de 404/401). */
  private readonly recarga = new Subject<void>();

  constructor() {
    merge(toObservable(this.id), this.recarga.pipe(map(() => this.id())))
      .pipe(
        tap(() => this.estado.set('cargando')),
        switchMap((id) =>
          this.servicio.detalle(id).pipe(
            map((operacion) => ({ operacion })),
            catchError((error: unknown) => of({ error })),
          ),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((r) => {
        if ('operacion' in r) {
          this.operacion.set(r.operacion);
          this.estado.set('lista');
          return;
        }
        if (r.error instanceof HttpErrorResponse && r.error.status === 401) return;
        this.estado.set(
          r.error instanceof HttpErrorResponse && r.error.status === 404
            ? 'no-encontrada'
            : 'error',
        );
      });
  }

  protected reintentar(): void {
    this.recarga.next();
  }
}

function filtrosDelHistorial(): Record<string, string | number> {
  const estado = (globalThis.history?.state ?? {}) as { filtros?: unknown };
  const filtros = estado.filtros;
  return filtros && typeof filtros === 'object' ? (filtros as Record<string, string | number>) : {};
}
