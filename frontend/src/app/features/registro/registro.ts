import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  type AbstractControl,
  FormControl,
  FormGroup,
  FormGroupDirective,
  ReactiveFormsModule,
  type ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { DateAdapter, MAT_DATE_FORMATS, MAT_DATE_LOCALE } from '@angular/material/core';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { catchError, map, of, startWith } from 'rxjs';
import {
  AdaptadorFechaChile,
  FORMATOS_FECHA_CHILE,
} from '../../shared/fechas/adaptador-fecha-chile';
import { SesionService } from '../../core/auth/sesion.service';
import { aIso, desdeIso } from '../../shared/fechas/fecha-iso';
import { MontoInput } from '../../shared/monto/monto-input';
import { CuentaPipe } from '../../shared/pipes/cuenta.pipe';
import { formatearRut } from '../../shared/pipes/rut.pipe';
import {
  type CalendarioHabil,
  esFechaHabil,
  fechaHabilValidator,
} from '../../shared/validators/fecha-habil.validator';
import { montoMinimoValidator } from '../../shared/validators/monto-minimo.validator';
import { rutValidator } from '../../shared/validators/rut.validator';
import { MENSAJE_GENERICO, MENSAJES_CAMPO, MENSAJES_GLOBALES } from './mensajes';
import type { CalendarioCatalogo, Catalogos, RegistroOperacionRequest } from './registro.model';
import { RegistroService } from './registro.service';

type EstadoCatalogos =
  { estado: 'cargando' } | { estado: 'error' } | { estado: 'listo'; datos: Catalogos };

/** Caracteres de control (saltos de línea, tabuladores, NUL): la misma regla que el BFF y el servicio. */
const CONTROL = /\p{Cc}/u;

function sinControlValidator(control: AbstractControl): ValidationErrors | null {
  // Tras trim, igual que el BFF y el servicio: un tabulador o salto al final se recorta, no se rechaza
  return CONTROL.test((control.value as string | null)?.trim() ?? '') ? { control: true } : null;
}

/** Nombre: sin espacios al inicio/fin, 2 a 120 caracteres; solo espacios cuenta como vacío. */
function nombreValidator(control: AbstractControl): ValidationErrors | null {
  const valor = (control.value as string | null)?.trim() ?? '';
  if (control.value && valor === '') return { required: true };
  if (valor === '') return null;
  const largo = [...valor].length;
  return largo < 2 || largo > 120 ? { largo: true } : null;
}

const CAMPOS = [
  'cuentaCargo',
  'rutBeneficiario',
  'nombreBeneficiario',
  'bancoAbonoCodigo',
  'cuentaAbono',
  'monto',
  'fechaCurse',
  'glosa',
] as const;
type Campo = (typeof CAMPOS)[number];

/** HU-03 / TAV-FE-03: registro de una transferencia de alto valor. */
@Component({
  selector: 'app-registro',
  imports: [
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    MatDatepickerModule,
    MatButtonModule,
    MatProgressBarModule,
    MontoInput,
    CuentaPipe,
  ],
  providers: [
    { provide: DateAdapter, useClass: AdaptadorFechaChile },
    { provide: MAT_DATE_FORMATS, useValue: FORMATOS_FECHA_CHILE },
    { provide: MAT_DATE_LOCALE, useValue: 'es-CL' },
  ],
  templateUrl: './registro.html',
  styleUrl: './registro.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Registro {
  private readonly servicio = inject(RegistroService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly sesion = inject(SesionService);
  private readonly router = inject(Router);
  private readonly formulario = viewChild.required(FormGroupDirective);

  protected readonly catalogos = toSignal(
    this.servicio.catalogos().pipe(
      map((datos): EstadoCatalogos => ({ estado: 'listo', datos })),
      catchError(() => of<EstadoCatalogos>({ estado: 'error' })),
      startWith<EstadoCatalogos>({ estado: 'cargando' }),
    ),
    { requireSync: true },
  );

  private readonly datos = computed(() => {
    const c = this.catalogos();
    return c.estado === 'listo' ? c.datos : null;
  });
  protected readonly cuentas = computed(() => this.datos()?.cuentas ?? []);
  protected readonly bancos = computed(() => this.datos()?.bancos ?? []);
  /** Calendario recargado tras un CORTE_HORARIO: reemplaza al de la carga inicial. */
  private readonly calendarioRecargado = signal<CalendarioCatalogo | null>(null);
  protected readonly calendario = computed<CalendarioHabil | null>(() => {
    const c = this.calendarioRecargado() ?? this.datos()?.calendario;
    if (!c) return null;
    return {
      minima: c.fechaMinimaCurse,
      maxima: c.hasta,
      feriados: new Set(c.feriados.map((f) => f.fecha)),
    };
  });
  protected readonly fechaMinima = computed(() => {
    const c = this.calendario();
    return c ? desdeIso(c.minima) : null;
  });
  protected readonly fechaMaxima = computed(() => {
    const c = this.calendario();
    return c ? desdeIso(c.maxima) : null;
  });
  protected readonly filtroFecha = (fecha: Date | null): boolean => {
    const c = this.calendario();
    return !!fecha && !!c && esFechaHabil(fecha, c);
  };

  protected readonly form = new FormGroup({
    cuentaCargo: new FormControl('', { nonNullable: true, validators: Validators.required }),
    rutBeneficiario: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, rutValidator],
    }),
    nombreBeneficiario: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, nombreValidator, sinControlValidator],
    }),
    bancoAbonoCodigo: new FormControl('', { nonNullable: true, validators: Validators.required }),
    cuentaAbono: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^[0-9]{1,20}$/)],
    }),
    monto: new FormControl<number | null>(null, [Validators.required, montoMinimoValidator]),
    fechaCurse: new FormControl<Date | null>(null, [
      Validators.required,
      fechaHabilValidator(() => this.calendario()),
    ]),
    glosa: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(100), sinControlValidator],
    }),
  });

  protected readonly enviando = signal(false);
  protected readonly errorGlobal = signal<string | null>(null);
  protected readonly mensajes = MENSAJES_CAMPO;

  /** Al salir del RUT se muestra con puntos (RutPipe). */
  protected formatearRut(): void {
    const control = this.form.controls.rutBeneficiario;
    if (control.valid) control.setValue(formatearRut(control.value), { emitEvent: false });
  }

  protected registrar(): void {
    if (this.form.invalid || this.enviando() || this.catalogos().estado !== 'listo') return;
    this.errorGlobal.set(null);
    this.enviando.set(true);
    this.servicio.registrar(this.solicitud()).subscribe({
      next: (operacion) => {
        this.enviando.set(false);
        this.formulario().resetForm();
        // HU-06: con CONSULTAR, el aviso lleva al detalle de la operación creada
        const puedeConsultar = this.sesion.tieneFuncionalidad('CONSULTAR');
        const aviso = this.snackBar.open(
          `Operación N° ${operacion.numero} registrada`,
          puedeConsultar ? 'Ver detalle' : 'Cerrar',
          { duration: 6000 },
        );
        if (puedeConsultar) {
          aviso.onAction().subscribe(() => void this.router.navigate(['/consulta', operacion.id]));
        }
      },
      error: (e: unknown) => {
        this.enviando.set(false);
        this.mostrarError(e);
      },
    });
  }

  /**
   * Pasaron las 16:00 con el formulario abierto: se pide de nuevo el calendario (fechaMinimaCurse ahora es
   * mañana) para que el selector ya no ofrezca hoy. La fecha queda marcada con el error hasta que se cambie.
   */
  private recargarCalendario(): void {
    this.servicio.calendario().subscribe({
      next: (c) => {
        this.calendarioRecargado.set(c);
        this.form.controls.fechaCurse.setErrors({ servidor: MENSAJES_CAMPO['CORTE_HORARIO'] });
      },
      error: () => undefined, // el mensaje global ya explica qué hacer
    });
  }

  private solicitud(): RegistroOperacionRequest {
    const v = this.form.getRawValue();
    const glosa = v.glosa.trim();
    return {
      cuentaCargo: v.cuentaCargo,
      rutBeneficiario: v.rutBeneficiario,
      nombreBeneficiario: v.nombreBeneficiario.trim(),
      bancoAbonoCodigo: v.bancoAbonoCodigo,
      cuentaAbono: v.cuentaAbono,
      monto: v.monto!,
      // yyyy-MM-dd con los componentes locales: sin desfase por zona horaria
      fechaCurse: aIso(v.fechaCurse!),
      ...(glosa ? { glosa } : {}),
    };
  }

  private mostrarError(e: unknown): void {
    if (!(e instanceof HttpErrorResponse)) {
      this.errorGlobal.set(MENSAJE_GENERICO);
      return;
    }
    if (e.status === 401) return; // lo resuelve el interceptor (redirige al login)
    const codigo = e.error?.codigo as string | undefined;
    if (codigo === 'CORTE_HORARIO') this.recargarCalendario();
    const errores = (e.error?.errores ?? []) as { campo: string; codigo: string }[];
    // Cada error del backend queda en su campo (setErrors) hasta que el usuario lo cambie
    let asignados = 0;
    for (const { campo, codigo: c } of errores) {
      if ((CAMPOS as readonly string[]).includes(campo)) {
        const control = this.form.controls[campo as Campo];
        control.setErrors({ servidor: MENSAJES_CAMPO[c] ?? MENSAJES_CAMPO['VALOR_INVALIDO'] });
        control.markAsTouched();
        asignados++;
      }
    }
    if (e.status === 400 && asignados > 0) {
      this.errorGlobal.set('Revise los campos indicados.');
      return;
    }
    this.errorGlobal.set(
      (codigo && MENSAJES_GLOBALES[codigo]) ??
        (e.status === 503 ? MENSAJES_GLOBALES['SERVICIO_NO_DISPONIBLE']! : MENSAJE_GENERICO),
    );
  }
}
