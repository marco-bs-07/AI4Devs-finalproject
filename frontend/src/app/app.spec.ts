import { provideRouter } from '@angular/router';
import { render, screen } from '@testing-library/angular';
import { App } from './app';

describe('App', () => {
  it('muestra la barra con el nombre del portal', async () => {
    await render(App, { providers: [provideRouter([])] });

    expect(screen.getByText('Banco Austral · Transferencias de Alto Valor')).toBeInTheDocument();
  });
});
