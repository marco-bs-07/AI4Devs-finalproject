/** Textos de UI para los códigos de error de §4 (spec HU-03). */
export const MENSAJES_CAMPO: Record<string, string> = {
  OBLIGATORIO: 'Campo obligatorio',
  VALOR_INVALIDO: 'Valor inválido',
  LONGITUD_INVALIDA: 'Largo no permitido',
  RUT_INVALIDO: 'RUT inválido',
  MONTO_INVALIDO: 'El monto mínimo es $1',
  FECHA_NO_HABIL: 'Debe seleccionar una fecha hábil',
  FECHA_FUERA_RANGO: 'La fecha debe estar entre hoy y 15 días más',
  CORTE_HORARIO: 'Después de las 16:00 la fecha de curse debe ser un día hábil posterior',
  CUENTA_ABONO_IGUAL_CARGO: 'La cuenta abono no puede ser la cuenta cargo',
  CUENTA_NO_PERTENECE: 'La cuenta cargo no pertenece a la empresa',
  BANCO_NO_PARTICIPA: 'El banco no participa en LBTR',
};

export const MENSAJES_GLOBALES: Record<string, string> = {
  CORTE_HORARIO:
    'Después de las 16:00 no se puede registrar con fecha de hoy. Elija el próximo día hábil.',
  CUENTA_ABONO_IGUAL_CARGO: 'La cuenta abono no puede ser la misma cuenta cargo.',
  CUENTA_NO_PERTENECE: 'La cuenta cargo no pertenece a la empresa activa.',
  BANCO_NO_PARTICIPA: 'El banco seleccionado no participa en LBTR.',
  SIN_FUNCIONALIDAD: 'No tiene la funcionalidad para registrar en la empresa activa.',
  SERVICIO_NO_DISPONIBLE: 'El servicio no está disponible. Intente nuevamente en unos minutos.',
};

export const MENSAJE_GENERICO = 'No fue posible registrar la operación. Intente nuevamente.';
