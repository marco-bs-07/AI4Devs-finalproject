import { Directive, ElementRef, forwardRef, HostListener, inject } from '@angular/core';
import { type ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';

/** 120000000 → '120.000.000' (separador de miles de Chile). */
export function formatearMiles(valor: number | null): string {
  if (valor === null || !Number.isFinite(valor)) return '';
  return String(valor).replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}

/** Texto escrito → entero (solo dígitos); vacío → null. "120.000.000" → 120000000. */
export function leerMonto(texto: string): number | null {
  const digitos = texto.replace(/\D/g, '');
  return digitos === '' ? null : Number(digitos);
}

/**
 * Campo de monto en pesos: muestra el formato de miles mientras se escribe y entrega al formulario un número
 * entero (los montos son enteros, CLAUDE.md).
 */
@Directive({
  selector: 'input[appMonto]',
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => MontoInput), multi: true },
  ],
  host: { inputmode: 'numeric', autocomplete: 'off' },
})
export class MontoInput implements ControlValueAccessor {
  private readonly input = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;
  private cambio: (valor: number | null) => void = () => undefined;
  private tocado: () => void = () => undefined;

  @HostListener('input')
  alEscribir(): void {
    const valor = leerMonto(this.input.value);
    this.input.value = formatearMiles(valor);
    this.cambio(valor);
  }

  @HostListener('blur')
  alSalir(): void {
    this.tocado();
  }

  writeValue(valor: number | null): void {
    this.input.value = formatearMiles(valor);
  }

  registerOnChange(fn: (valor: number | null) => void): void {
    this.cambio = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.tocado = fn;
  }

  setDisabledState(deshabilitado: boolean): void {
    this.input.disabled = deshabilitado;
  }
}
