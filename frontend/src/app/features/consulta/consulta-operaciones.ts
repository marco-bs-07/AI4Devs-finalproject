import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  type AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  type ValidationErrors,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { DateAdapter, MAT_DATE_FORMATS, MAT_DATE_LOCALE } from '@angular/material/core';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, type PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, type ParamMap, Router, RouterLink } from '@angular/router';
import { catchError, map, of, switchMap, tap } from 'rxjs';
import {
  AdaptadorFechaChile,
  FORMATOS_FECHA_CHILE,
} from '../../shared/fechas/adaptador-fecha-chile';
import { aIso, desdeIso } from '../../shared/fechas/fecha-iso';
import { formatearFecha, formatearMonto } from '../firma/bandeja-firma';
import { ConsultaService } from './consulta.service';
import {
  ESTADOS,
  type EstadoOperacion,
  type FiltroConsulta,
  type PaginaOperaciones,
} from './consulta.model';
import { nombreEstado } from './etiquetas';

export const TAMANOS = [10, 20, 50] as const;
const TAMANO_POR_DEFECTO = 20;
/** Rango máximo de fechas de curse, ambos extremos incluidos (igual que el BFF y ms-operaciones). */
export const RANGO_MAXIMO_DIAS = 366;

/** Días entre dos fechas 'yyyy-MM-dd' contando ambos extremos; negativo si desde > hasta. */
function diasIncluidos(desde: string, hasta: string): number {
  const utc = (iso: string) => {
    const [a, m, d] = iso.split('-').map(Number);
    return Date.UTC(a, m - 1, d);
  };
  return Math.round((utc(hasta) - utc(desde)) / 86_400_000) + 1;
}

/** Error del rango: 'rango' si desde > hasta, 'rangoExcedido' si supera RANGO_MAXIMO_DIAS. */
function errorDeRango(desde: string, hasta: string): 'rango' | 'rangoExcedido' | null {
  const dias = diasIncluidos(desde, hasta);
  if (dias < 1) return 'rango';
  return dias > RANGO_MAXIMO_DIAS ? 'rangoExcedido' : null;
}

/**
 * Filtro desde la query string. Un valor manipulado o inválido se descarta (se usa el valor por defecto) en vez de
 * provocar un 400: la URL es del usuario y puede venir de un marcador viejo.
 */
export function filtroDesdeQuery(params: ParamMap): FiltroConsulta {
  const filtro: FiltroConsulta = {};
  const estado = params.get('estado');
  if (estado && (ESTADOS as readonly string[]).includes(estado)) {
    filtro.estado = estado as EstadoOperacion;
  }
  const desde = params.get('desde');
  const hasta = params.get('hasta');
  if (desde && desdeIso(desde)) filtro.desde = desde;
  if (hasta && desdeIso(hasta)) filtro.hasta = hasta;
  if (filtro.desde && filtro.hasta && errorDeRango(filtro.desde, filtro.hasta)) {
    delete filtro.desde;
    delete filtro.hasta;
  }
  const pagina = Number(params.get('pagina'));
  if (params.get('pagina') && Number.isInteger(pagina) && pagina > 0) filtro.pagina = pagina;
  const tamano = Number(params.get('tamano'));
  if ((TAMANOS as readonly number[]).includes(tamano) && tamano !== TAMANO_POR_DEFECTO) {
    filtro.tamano = tamano;
  }
  return filtro;
}

/**
 * "Desde" no puede ser posterior a "hasta" ni el rango superar 366 días (el BFF y ms-operaciones vuelven a
 * validarlo).
 */
function rangoValido(grupo: AbstractControl): ValidationErrors | null {
  const { desde, hasta } = grupo.value as { desde: Date | null; hasta: Date | null };
  if (!desde || !hasta) return null;
  const error = errorDeRango(aIso(desde), aIso(hasta));
  return error ? { [error]: true } : null;
}

type Estado = 'cargando' | 'lista' | 'error';

/**
 * Consulta de operaciones (HU-06): filtros por estado y fecha de curse, tabla paginada (la última registrada
 * primero) y enlace al detalle. Los filtros y la página viven en la query string, así "volver" desde el detalle
 * conserva el listado. Cuentas completas (decisión D4).
 */
@Component({
  selector: 'app-consulta-operaciones',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatDatepickerModule,
    MatFormFieldModule,
    MatInputModule,
    MatPaginatorModule,
    MatSelectModule,
  ],
  providers: [
    { provide: DateAdapter, useClass: AdaptadorFechaChile },
    { provide: MAT_DATE_FORMATS, useValue: FORMATOS_FECHA_CHILE },
    { provide: MAT_DATE_LOCALE, useValue: 'es-CL' },
  ],
  templateUrl: './consulta-operaciones.html',
  styleUrl: './consulta-operaciones.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConsultaOperaciones {
  private readonly servicio = inject(ConsultaService);
  private readonly router = inject(Router);
  private readonly ruta = inject(ActivatedRoute);

  protected readonly estados = ESTADOS;
  protected readonly tamanos = TAMANOS;
  protected readonly nombreEstado = nombreEstado;
  protected readonly formatearMonto = formatearMonto;
  protected readonly formatearFecha = formatearFecha;

  protected readonly form = new FormGroup(
    {
      estado: new FormControl<EstadoOperacion | ''>('', { nonNullable: true }),
      desde: new FormControl<Date | null>(null),
      hasta: new FormControl<Date | null>(null),
    },
    { validators: rangoValido },
  );

  protected readonly estado = signal<Estado>('cargando');
  protected readonly pagina = signal<PaginaOperaciones | null>(null);
  protected readonly filtro = signal<FiltroConsulta>({});

  constructor() {
    this.ruta.queryParamMap
      .pipe(
        map(filtroDesdeQuery),
        tap((filtro) => {
          this.filtro.set(filtro);
          this.form.setValue(
            {
              estado: filtro.estado ?? '',
              desde: filtro.desde ? desdeIso(filtro.desde) : null,
              hasta: filtro.hasta ? desdeIso(filtro.hasta) : null,
            },
            { emitEvent: false },
          );
          this.estado.set('cargando');
        }),
        switchMap((filtro) =>
          this.servicio.listar(filtro).pipe(
            map((pagina) => ({ pagina })),
            catchError((error: unknown) => of({ error })),
          ),
        ),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((r) => {
        if ('pagina' in r) {
          this.pagina.set(r.pagina);
          this.estado.set('lista');
        } else if (!(r.error instanceof HttpErrorResponse && r.error.status === 401)) {
          this.estado.set('error');
        }
      });
  }

  protected buscar(): void {
    if (this.form.invalid) return;
    const { estado, desde, hasta } = this.form.getRawValue();
    // Buscar siempre vuelve a consultar, aunque los filtros no cambien (pueden haber llegado operaciones nuevas).
    this.navegar(
      {
        estado: estado || undefined,
        desde: desde ? aIso(desde) : undefined,
        hasta: hasta ? aIso(hasta) : undefined,
        tamano: this.filtro().tamano,
      },
      true,
    );
  }

  protected limpiar(): void {
    this.navegar({ tamano: this.filtro().tamano });
  }

  protected cambiarPagina(evento: PageEvent): void {
    const tamanoCambio = evento.pageSize !== (this.filtro().tamano ?? TAMANO_POR_DEFECTO);
    this.navegar({
      ...this.filtro(),
      pagina: tamanoCambio ? undefined : evento.pageIndex,
      tamano: evento.pageSize,
    });
  }

  protected reintentar(): void {
    this.navegar({ ...this.filtro() }, true);
  }

  /** Los filtros a conservar al volver desde el detalle. */
  protected queryActual(): Record<string, string | number> {
    return Object.fromEntries(
      Object.entries(this.filtro()).filter(([, v]) => v !== undefined),
    ) as Record<string, string | number>;
  }

  protected tamanoActual(): number {
    return this.filtro().tamano ?? TAMANO_POR_DEFECTO;
  }

  private navegar(filtro: FiltroConsulta, recargar = false): void {
    const queryParams: Record<string, string | number> = {};
    for (const [clave, valor] of Object.entries(filtro)) {
      if (valor === undefined || valor === '') continue;
      if (clave === 'pagina' && valor === 0) continue;
      if (clave === 'tamano' && valor === TAMANO_POR_DEFECTO) continue;
      queryParams[clave] = valor as string | number;
    }
    void this.router.navigate([], {
      relativeTo: this.ruta,
      queryParams,
      onSameUrlNavigation: recargar ? 'reload' : 'ignore',
    });
  }
}
