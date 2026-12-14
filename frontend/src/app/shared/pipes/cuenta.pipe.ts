import { Pipe, type PipeTransform } from '@angular/core';

/** Cuenta enmascarada: '0011223344' → '****3344' (CLAUDE.md). */
export function enmascararCuenta(numero: string | null | undefined): string {
  if (!numero) return '';
  return numero.length <= 4 ? numero : `****${numero.slice(-4)}`;
}

@Pipe({ name: 'cuenta' })
export class CuentaPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    return enmascararCuenta(valor);
  }
}
