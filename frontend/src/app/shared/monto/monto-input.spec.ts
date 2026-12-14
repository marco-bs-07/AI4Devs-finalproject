import { Component } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { MontoInput, formatearMiles, leerMonto } from './monto-input';

describe('formato de miles del monto (T9)', () => {
  it('formatea y lee', () => {
    expect(formatearMiles(120000000)).toBe('120.000.000');
    expect(formatearMiles(1)).toBe('1');
    expect(formatearMiles(null)).toBe('');
    expect(leerMonto('120.000.000')).toBe(120000000);
    expect(leerMonto('$ 1.5')).toBe(15);
    expect(leerMonto('')).toBeNull();
  });
});

@Component({
  imports: [ReactiveFormsModule, MontoInput],
  template: `<label for="m">Monto</label><input id="m" appMonto [formControl]="control" />`,
})
class Anfitrion {
  control = new FormControl<number | null>(null);
}

describe('MontoInput', () => {
  it('muestra los miles al escribir y entrega un número entero', async () => {
    const { fixture } = await render(Anfitrion);
    await userEvent.setup().type(screen.getByLabelText('Monto'), '120000000');

    expect(screen.getByLabelText('Monto')).toHaveValue('120.000.000');
    expect(fixture.componentInstance.control.value).toBe(120000000);
  });

  it('al reiniciar el control queda vacío', async () => {
    const { fixture } = await render(Anfitrion);
    fixture.componentInstance.control.setValue(5000);
    expect(screen.getByLabelText('Monto')).toHaveValue('5.000');
    fixture.componentInstance.control.reset();
    expect(screen.getByLabelText('Monto')).toHaveValue('');
  });
});
