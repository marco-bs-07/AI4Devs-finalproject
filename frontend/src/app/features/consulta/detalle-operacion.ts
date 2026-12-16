import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, filter, map, merge, of, switchMap, tap } from 'rxjs';
import { SesionService } from '../../core/auth/sesion.service';
import { RELOJ, hoyEnChile } from '../../shared/fechas/hoy-chile';
import { formatearRut } from '../../shared/pipes/rut.pipe';
import { formatearFecha, formatearMonto } from '../firma/bandeja-firma';
import type { OperacionDetalle, UsuarioRef } from './consulta.model';
import { ConfirmarAnulacionDialog, type DatosConfirmarAnulacion } from './confirmar-anulacion';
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

const ANULABLES = new Set(['REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA']);

/**
 * HU-07: el botón "Anular operación" aparece con ANULAR, un estado anulable, sin cargo y la fecha de curse desde
 * hoy en Chile (D3). Se calcula sobre la operación cargada; el servicio vuelve a validar.
 */
export function esAnulable(op: OperacionDetalle, hoy: string): boolean {
  return ANULABLES.has(op.estado) && op.estadoCargo === 'SIN_CARGO' && op.fechaCurse >= hoy;
}

const ERROR_ANULACION = 'No se pudo anular la operación. Intente nuevamente.';

/**
 * Detalle de una operación (HU-06): datos, estado del cargo, firmas (quién, cuándo y con qué grupo), liberación e
 * historial completo (decisión D3), con el nombre y el RUT de cada usuario (D2). Cuentas completas (D4). Desde
 * HU-07, el botón "Anular operación" con su diálogo de confirmación.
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
  private readonly sesion = inject(SesionService);
  private readonly dialogo = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly reloj = inject(RELOJ);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly titulo = viewChild<ElementRef<HTMLElement>>('titulo');
  /** Tras anular, el botón desaparece: el foco pasa al título recargado para no quedar en el body. */
  private enfocarTitulo = false;

  /** :id de la ruta (withComponentInputBinding). */
  readonly id = input.required<string>();

  protected readonly estado = signal<Estado>('cargando');
  protected readonly operacion = signal<OperacionDetalle | null>(null);
  /** Durante el diálogo y la petición: un doble clic no abre dos diálogos ni anula dos veces. */
  protected readonly anulando = signal(false);
  protected readonly puedeAnular = computed(() => {
    const op = this.operacion();
    return (
      op !== null &&
      this.sesion.tieneFuncionalidad('ANULAR') &&
      esAnulable(op, hoyEnChile(this.reloj()))
    );
  });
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
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((r) => {
        if ('operacion' in r) {
          this.operacion.set(r.operacion);
          this.estado.set('lista');
          if (this.enfocarTitulo) {
            this.enfocarTitulo = false;
            afterNextRender(() => this.titulo()?.nativeElement.focus(), {
              injector: this.injector,
            });
          }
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

  /**
   * HU-07 (E10): confirma y anula. Con éxito, aviso y recarga; un 409 muestra el motivo del servicio y recarga
   * (la operación cambió); 403, 404 y 503 muestran un error genérico; el 401 lo maneja el interceptor.
   */
  protected anular(): void {
    const op = this.operacion();
    if (!op || this.anulando()) return;
    this.anulando.set(true);
    const datos: DatosConfirmarAnulacion = {
      numero: op.numero,
      nombreBeneficiario: op.nombreBeneficiario,
      monto: op.monto,
    };
    this.dialogo
      .open<ConfirmarAnulacionDialog, DatosConfirmarAnulacion, boolean>(ConfirmarAnulacionDialog, {
        data: datos,
        autoFocus: 'first-tabbable',
        ariaDescribedBy: 'aviso-anulacion',
      })
      .afterClosed()
      .pipe(
        tap((confirmado) => {
          if (confirmado !== true) this.anulando.set(false);
        }),
        filter((confirmado) => confirmado === true),
        switchMap(() =>
          this.servicio.anular(op.id).pipe(
            tap(() => {
              this.snackBar.open(`Operación N° ${op.numero} anulada`, 'Cerrar', { duration: 6000 });
              this.enfocarTitulo = true;
              this.recarga.next();
            }),
            catchError((error: unknown) => {
              this.informarError(error);
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({ complete: () => this.anulando.set(false) });
  }

  private informarError(error: unknown): void {
    if (!(error instanceof HttpErrorResponse)) {
      this.snackBar.open(ERROR_ANULACION, 'Cerrar', { duration: 6000 });
      return;
    }
    if (error.status === 401) return;
    const cuerpo = error.error as { codigo?: string; detail?: string } | null;
    if (error.status === 409 && cuerpo?.codigo === 'ESTADO_INVALIDO') {
      this.snackBar.open(cuerpo.detail ?? 'La operación no se puede anular', 'Cerrar', {
        duration: 6000,
      });
      this.enfocarTitulo = true;
      this.recarga.next();
      return;
    }
    this.snackBar.open(ERROR_ANULACION, 'Cerrar', { duration: 6000 });
  }
}

function filtrosDelHistorial(): Record<string, string | number> {
  const estado = (globalThis.history?.state ?? {}) as { filtros?: unknown };
  const filtros = estado.filtros;
  return filtros && typeof filtros === 'object' ? (filtros as Record<string, string | number>) : {};
}
