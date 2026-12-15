import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { CuentaPipe } from '../../shared/pipes/cuenta.pipe';
import type { OperacionPorFirmar, ResultadoFirma } from './firma.model';
import { FirmaService } from './firma.service';

export const MAXIMO_LOTE = 10;

/** 120000000 → "$120.000.000" (separador de miles chileno, sin depender del locale del navegador). */
export const formatearMonto = (monto: number): string =>
  `$${String(monto).replace(/\B(?=(\d{3})+(?!\d))/g, '.')}`;

/** "2026-12-15" → "15/12/2026". */
export const formatearFecha = (iso: string): string => iso.split('-').reverse().join('/');

const ESTADOS: Record<string, string> = {
  REGISTRADA: 'Registrada',
  FIRMA_PARCIAL: 'Firma parcial',
  FIRMADA: 'Firmada',
};

/** Línea del resultado, como el wireframe de readme §1.3. */
export function describirResultado(r: ResultadoFirma): string {
  switch (r.resultado) {
    case 'FIRMA_COMPLETA':
      return `Firmada (grupo "${r.grupo}")`;
    case 'FIRMA_PARCIAL':
      return `Firma parcial (faltan firmas del grupo "${r.grupo}")`;
    default:
      return `Rechazada: ${r.mensaje ?? r.codigoError ?? 'motivo desconocido'}`;
  }
}

type Estado = 'cargando' | 'lista' | 'error';

/**
 * Bandeja de firma (HU-04): REGISTRADA y FIRMA_PARCIAL que el usuario puede firmar ahora, selección por fila de
 * hasta 10, clave dinámica y resultado por operación. "Confirmar" se deshabilita mientras la firma está en curso:
 * un doble click gastaría la clave con la segunda petición.
 */
@Component({
  selector: 'app-bandeja-firma',
  imports: [MatButtonModule, MatCheckboxModule, CuentaPipe],
  templateUrl: './bandeja-firma.html',
  styleUrl: './bandeja-firma.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BandejaFirma {
  private readonly servicio = inject(FirmaService);

  protected readonly estado = signal<Estado>('cargando');
  protected readonly operaciones = signal<OperacionPorFirmar[]>([]);
  protected readonly seleccion = signal<ReadonlySet<string>>(new Set());
  protected readonly avisoMaximo = signal(false);

  protected readonly pidiendoClave = signal(false);
  protected readonly codigo = signal('');
  protected readonly enviando = signal(false);
  protected readonly errorClave = signal<string | null>(null);

  protected readonly resultados = signal<ResultadoFirma[] | null>(null);

  protected readonly cantidad = computed(() => this.seleccion().size);
  protected readonly codigoCompleto = computed(() => /^[0-9]{6}$/.test(this.codigo()));

  protected readonly formatearMonto = formatearMonto;
  protected readonly formatearFecha = formatearFecha;
  protected readonly describir = describirResultado;
  protected readonly nombreEstado = (e: string | null) => (e ? (ESTADOS[e] ?? e) : '');

  constructor() {
    this.cargar();
  }

  protected seleccionada(id: string): boolean {
    return this.seleccion().has(id);
  }

  /** Marca o desmarca una fila; la undécima no se marca y aparece el aviso. */
  protected alternar(id: string, marcar: boolean): void {
    const actual = new Set(this.seleccion());
    if (marcar && !actual.has(id) && actual.size >= MAXIMO_LOTE) {
      this.avisoMaximo.set(true);
      // Fuerza a la vista a dejar el checkbox desmarcado
      this.seleccion.set(new Set(actual));
      return;
    }
    if (marcar) actual.add(id);
    else actual.delete(id);
    this.avisoMaximo.set(false);
    this.seleccion.set(actual);
  }

  protected abrirClave(): void {
    this.codigo.set('');
    this.errorClave.set(null);
    this.pidiendoClave.set(true);
  }

  protected cancelarClave(): void {
    if (this.enviando()) return;
    this.pidiendoClave.set(false);
  }

  /** Solo dígitos y como máximo 6 (el código es texto: conserva los ceros). */
  protected escribirCodigo(valor: string): void {
    this.codigo.set(valor.replace(/\D/g, '').slice(0, 6));
  }

  protected confirmar(): void {
    if (!this.codigoCompleto() || this.enviando()) return;
    // Se envían en el orden de la bandeja
    const ids = this.operaciones()
      .map((o) => o.id)
      .filter((id) => this.seleccion().has(id));
    this.enviando.set(true);
    this.errorClave.set(null);
    this.servicio.firmar(ids, this.codigo()).subscribe({
      next: (respuesta) => {
        this.enviando.set(false);
        this.pidiendoClave.set(false);
        this.resultados.set(respuesta.resultados);
      },
      error: (error: unknown) => {
        this.enviando.set(false);
        const e = error instanceof HttpErrorResponse ? error : null;
        const codigo = (e?.error as { codigo?: string } | null)?.codigo;
        if (e?.status === 401 && codigo === 'TOTP_INVALIDO') {
          // El diálogo sigue abierto para ingresar la clave nueva
          this.codigo.set('');
          this.errorClave.set('Clave dinámica inválida');
          return;
        }
        if (e?.status === 401) {
          this.pidiendoClave.set(false); // sesión vencida: el interceptor lleva al login
          return;
        }
        this.errorClave.set('No se pudo firmar. Intente nuevamente.');
      },
    });
  }

  protected aceptarResultado(): void {
    this.resultados.set(null);
    this.seleccion.set(new Set());
    this.avisoMaximo.set(false);
    this.cargar();
  }

  protected numeroDe(r: ResultadoFirma): string {
    return r.numero === null ? '—' : String(r.numero);
  }

  protected reintentar(): void {
    this.cargar();
  }

  private cargar(): void {
    this.estado.set('cargando');
    this.servicio.bandeja().subscribe({
      next: (operaciones) => {
        this.operaciones.set(operaciones);
        // Una operación que ya no está en la bandeja deja de estar seleccionada
        const vigentes = new Set(operaciones.map((o) => o.id));
        this.seleccion.set(new Set([...this.seleccion()].filter((id) => vigentes.has(id))));
        this.estado.set('lista');
      },
      error: () => this.estado.set('error'),
    });
  }
}
