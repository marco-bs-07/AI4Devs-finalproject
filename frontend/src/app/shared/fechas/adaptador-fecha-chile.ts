import { Injectable } from '@angular/core';
import { type MatDateFormats, NativeDateAdapter } from '@angular/material/core';

/** Formato de Chile en el datepicker: dd-mm-aaaa (también acepta dd/mm/aaaa al escribir a mano). */
@Injectable()
export class AdaptadorFechaChile extends NativeDateAdapter {
  override parse(valor: unknown): Date | null {
    if (typeof valor !== 'string' || valor.trim() === '') return null;
    const m = /^(\d{1,2})[-/](\d{1,2})[-/](\d{4})$/.exec(valor.trim());
    if (!m) return this.invalid();
    const [dia, mes, anio] = [Number(m[1]), Number(m[2]), Number(m[3])];
    const fecha = new Date(anio, mes - 1, dia);
    return fecha.getFullYear() === anio && fecha.getMonth() === mes - 1 && fecha.getDate() === dia
      ? fecha
      : this.invalid();
  }

  override format(fecha: Date, formato: object): string {
    if (formato === FORMATO_ENTRADA) {
      const dd = String(fecha.getDate()).padStart(2, '0');
      const mm = String(fecha.getMonth() + 1).padStart(2, '0');
      return `${dd}-${mm}-${fecha.getFullYear()}`;
    }
    return super.format(fecha, formato);
  }
}

const FORMATO_ENTRADA = { formato: 'dd-mm-aaaa' };

export const FORMATOS_FECHA_CHILE: MatDateFormats = {
  parse: { dateInput: FORMATO_ENTRADA },
  display: {
    dateInput: FORMATO_ENTRADA,
    monthYearLabel: { year: 'numeric', month: 'short' },
    dateA11yLabel: { year: 'numeric', month: 'long', day: 'numeric' },
    monthYearA11yLabel: { year: 'numeric', month: 'long' },
  },
};
