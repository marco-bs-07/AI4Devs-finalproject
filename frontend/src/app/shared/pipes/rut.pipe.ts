import { Pipe, type PipeTransform } from '@angular/core';
import { normalizarRut } from '../validators/rut.validator';

/** '76543210-3' → '76.543.210-3'. Si no es un RUT válido se devuelve tal cual. */
export function formatearRut(texto: string | null | undefined): string {
  const rut = normalizarRut(texto);
  if (!rut) return texto ?? '';
  const [numero, dv] = rut.split('-') as [string, string];
  return `${numero.replace(/\B(?=(\d{3})+(?!\d))/g, '.')}-${dv}`;
}

@Pipe({ name: 'rut' })
export class RutPipe implements PipeTransform {
  transform(valor: string | null | undefined): string {
    return formatearRut(valor);
  }
}
