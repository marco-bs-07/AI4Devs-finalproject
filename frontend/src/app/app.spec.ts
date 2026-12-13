import { provideRouter } from '@angular/router';
import { render } from '@testing-library/angular';
import { App } from './app';

describe('App', () => {
  it('es solo el contenedor del router', async () => {
    const { container } = await render(App, { providers: [provideRouter([])] });

    expect(container.querySelector('router-outlet')).not.toBeNull();
  });
});
