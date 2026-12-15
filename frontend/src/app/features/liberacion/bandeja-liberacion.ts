import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { CuentaPipe } from '../../shared/pipes/cuenta.pipe';
import { MAXIMO_LOTE, formatearFecha, formatearMonto } from '../firma/bandeja-firma';
import type { OperacionLiberable, ResultadoLiberacion, SaldoCuenta } from './liberacion.model';
import { LiberacionService } from './liberacion.service';

/**
 * Suma exacta de los montos con BigInt: 10 montos grandes pueden superar Number.MAX_SAFE_INTEGER, y el total de la
 * confirmación no debe redondearse.
 */
export function totalExacto(montos: number[]): string {
  const total = montos.reduce((suma, m) => suma + BigInt(m), 0n);
  return `$${total.toString().replace(/\B(?=(\d{3})+(?!\d))/g, '.')}`;
}

/** Línea del resultado (spec HU-05, frontend). */
export function describirLiberacion(r: ResultadoLiberacion): string {
  if (r.resultado === 'LIBERADA') {
    if (r.estadoCargo === 'PENDIENTE' && r.fechaCurse) {
      const [, mes, dia] = r.fechaCurse.split('-');
      return `Liberada (cargo programado para el ${dia}/${mes})`;
    }
    return 'Liberada (cargo aplicado)';
  }
  return `Rechazada: ${r.mensaje ?? r.codigoError ?? 'motivo desconocido'}`;
}

type Estado = 'cargando' | 'lista' | 'error';

/**
 * Bandeja de liberación (HU-05): saldos de las cuentas de la empresa como encabezado, aviso de corte de las 16:00,
 * FIRMADAS con selección de hasta 10 (las de hoy, deshabilitadas desde las 16:00), confirmación con el total y
 * resultado por operación. "Liberar" se deshabilita mientras la petición está en curso: sin doble envío.
 */
@Component({
  selector: 'app-bandeja-liberacion',
  imports: [MatButtonModule, MatCheckboxModule, CuentaPipe],
  templateUrl: './bandeja-liberacion.html',
  styleUrl: './bandeja-liberacion.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BandejaLiberacion {
  private readonly servicio = inject(LiberacionService);

  protected readonly estado = signal<Estado>('cargando');
  protected readonly corteHorario = signal(false);
  protected readonly saldos = signal<SaldoCuenta[] | null>(null);
  protected readonly operaciones = signal<OperacionLiberable[]>([]);
  protected readonly seleccion = signal<ReadonlySet<string>>(new Set());
  protected readonly avisoMaximo = signal(false);

  protected readonly confirmando = signal(false);
  protected readonly enviando = signal(false);
  protected readonly errorEnvio = signal<string | null>(null);
  protected readonly resultados = signal<ResultadoLiberacion[] | null>(null);

  protected readonly cantidad = computed(() => this.seleccion().size);
  protected readonly seleccionadas = computed(() =>
    this.operaciones().filter((o) => this.seleccion().has(o.id)),
  );
  protected readonly total = computed(() => totalExacto(this.seleccionadas().map((o) => o.monto)));

  protected readonly formatearMonto = formatearMonto;
  protected readonly formatearFecha = formatearFecha;
  protected readonly describir = describirLiberacion;

  constructor() {
    this.cargar();
  }

  protected seleccionada(id: string): boolean {
    return this.seleccion().has(id);
  }

  /** Marca o desmarca una fila liberable; la undécima no se marca y aparece el aviso. */
  protected alternar(op: OperacionLiberable, marcar: boolean): void {
    const actual = new Set(this.seleccion());
    if (marcar && (!op.liberableAhora || (!actual.has(op.id) && actual.size >= MAXIMO_LOTE))) {
      if (op.liberableAhora) this.avisoMaximo.set(true);
      this.seleccion.set(new Set(actual));
      return;
    }
    if (marcar) actual.add(op.id);
    else actual.delete(op.id);
    this.avisoMaximo.set(false);
    this.seleccion.set(actual);
  }

  protected abrirConfirmacion(): void {
    if (this.cantidad() === 0) return;
    this.errorEnvio.set(null);
    this.confirmando.set(true);
  }

  protected cancelar(): void {
    if (this.enviando()) return;
    this.confirmando.set(false);
  }

  protected liberar(): void {
    if (this.enviando() || this.cantidad() === 0) return;
    // En el orden de la bandeja
    const ids = this.seleccionadas().map((o) => o.id);
    this.enviando.set(true);
    this.errorEnvio.set(null);
    this.servicio.liberar(ids).subscribe({
      next: (respuesta) => {
        this.enviando.set(false);
        this.confirmando.set(false);
        this.resultados.set(respuesta.resultados);
      },
      error: (error: unknown) => {
        this.enviando.set(false);
        this.confirmando.set(false);
        if (error instanceof HttpErrorResponse && error.status === 401) return; // el interceptor lleva al login
        // No se sabe qué se alcanzó a liberar: se recarga la bandeja para mostrar lo vigente
        this.errorEnvio.set(
          'No se pudo completar la liberación. Revise la bandeja e intente nuevamente.',
        );
        this.seleccion.set(new Set());
        this.cargar();
      },
    });
  }

  protected aceptarResultado(): void {
    this.resultados.set(null);
    this.seleccion.set(new Set());
    this.avisoMaximo.set(false);
    this.cargar();
  }

  protected numeroDe(r: ResultadoLiberacion): string {
    return r.numero === null ? '—' : String(r.numero);
  }

  protected reintentar(): void {
    this.cargar();
  }

  private cargar(): void {
    this.estado.set('cargando');
    this.servicio.bandeja().subscribe({
      next: (bandeja) => {
        this.corteHorario.set(bandeja.corteHorario);
        this.saldos.set(bandeja.saldos);
        this.operaciones.set(bandeja.operaciones);
        // Una operación que ya no está o dejó de ser liberable deja de estar seleccionada
        const vigentes = new Set(
          bandeja.operaciones.filter((o) => o.liberableAhora).map((o) => o.id),
        );
        this.seleccion.set(new Set([...this.seleccion()].filter((id) => vigentes.has(id))));
        this.estado.set('lista');
      },
      error: () => this.estado.set('error'),
    });
  }
}
