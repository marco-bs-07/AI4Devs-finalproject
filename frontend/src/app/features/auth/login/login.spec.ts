import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { SESION_ANA } from '../../../core/auth/sesion.fixtures';
import { SesionService } from '../../../core/auth/sesion.service';
import { Login } from './login';

/** T18: formulario de login. */
async function renderizar() {
  const vista = await render(Login, {
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  const navegar = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  return {
    vista,
    http: TestBed.inject(HttpTestingController),
    navegar,
    usuario: userEvent.setup(),
  };
}

const boton = () => screen.getByRole('button', { name: 'Ingresar' });

describe('Login', () => {
  it('con un RUT inválido muestra "RUT inválido" y deshabilita Ingresar', async () => {
    const { usuario } = await renderizar();
    await usuario.type(screen.getByLabelText('RUT'), '12.345.678-9');
    await usuario.type(screen.getByLabelText('Contraseña'), 'Austral2026!');
    await usuario.tab();

    expect(await screen.findByText('RUT inválido')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('con datos válidos envía el login y navega al inicio', async () => {
    const { usuario, http, navegar } = await renderizar();
    await usuario.type(screen.getByLabelText('RUT'), '12.345.678-5');
    await usuario.type(screen.getByLabelText('Contraseña'), 'Austral2026!');
    expect(boton()).toBeEnabled();
    await usuario.click(boton());

    const req = http.expectOne('/api/v1/auth/login');
    expect(req.request.body).toEqual({ rut: '12.345.678-5', password: 'Austral2026!' });
    req.flush(SESION_ANA);

    expect(navegar).toHaveBeenCalledWith('/');
    expect(TestBed.inject(SesionService).sesion()).toEqual(SESION_ANA);
  });

  it('un 401 muestra el mensaje genérico sin redirigir', async () => {
    const { usuario, http, navegar, vista } = await renderizar();
    await usuario.type(screen.getByLabelText('RUT'), '12345678-5');
    await usuario.type(screen.getByLabelText('Contraseña'), 'incorrecta');
    await usuario.click(boton());

    http
      .expectOne('/api/v1/auth/login')
      .flush({ codigo: 'CREDENCIALES_INVALIDAS' }, { status: 401, statusText: 'Unauthorized' });
    vista.detectChanges();

    expect(screen.getByRole('alert')).toHaveTextContent('RUT o contraseña incorrectos');
    expect(navegar).not.toHaveBeenCalled();
    expect(boton()).toBeEnabled();
  });

  it('un 403 SIN_EMPRESAS muestra el detalle del BFF', async () => {
    const { usuario, http, vista } = await renderizar();
    await usuario.type(screen.getByLabelText('RUT'), '9876543-3');
    await usuario.type(screen.getByLabelText('Contraseña'), 'Austral2026!');
    await usuario.click(boton());

    http
      .expectOne('/api/v1/auth/login')
      .flush(
        { codigo: 'SIN_EMPRESAS', detail: 'No tiene empresas habilitadas' },
        { status: 403, statusText: 'Forbidden' },
      );
    vista.detectChanges();

    expect(screen.getByRole('alert')).toHaveTextContent('No tiene empresas habilitadas');
  });
});
