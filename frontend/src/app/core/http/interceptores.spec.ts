import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { SesionService } from '../auth/sesion.service';
import {
  credencialesInterceptor,
  noAutenticadoInterceptor,
  nuevoCorrelationId,
} from './interceptores';

/** T19: el 401 lleva al login salvo en el propio login y en la carga inicial de la sesión (sin bucle). */
describe('interceptores', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let navegar: jest.SpyInstance;
  let limpiar: jest.SpyInstance;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([credencialesInterceptor, noAutenticadoInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    navegar = jest.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    limpiar = jest.spyOn(TestBed.inject(SesionService), 'limpiar');
  });

  afterEach(() => backend.verify());

  async function responder401(url: string): Promise<void> {
    const peticion = firstValueFrom(http.get(url));
    backend
      .expectOne(url)
      .flush({ codigo: 'NO_AUTENTICADO' }, { status: 401, statusText: 'Unauthorized' });
    await expect(peticion).rejects.toMatchObject({ status: 401 });
  }

  it('envía la cookie y un X-Correlation-Id', () => {
    http.get('/api/v1/salud').subscribe();
    const req = backend.expectOne('/api/v1/salud');
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.headers.get('X-Correlation-Id')).toMatch(/^[0-9a-f-]{36}$/);
    req.flush({});
  });

  it('un 401 de otra ruta limpia la sesión y redirige a /login', async () => {
    await responder401('/api/v1/salud');
    expect(limpiar).toHaveBeenCalled();
    expect(navegar).toHaveBeenCalledWith(['/login']);
  });

  it.each(['/api/v1/sesion', '/api/v1/auth/login'])('un 401 de %s no redirige', async (url) => {
    await responder401(url);
    expect(navegar).not.toHaveBeenCalled();
  });

  it('un 401 TOTP_INVALIDO (clave dinámica incorrecta) no cierra la sesión (HU-04)', async () => {
    const peticion = firstValueFrom(http.post('/api/v1/operaciones/firmas', {}));
    backend
      .expectOne('/api/v1/operaciones/firmas')
      .flush({ codigo: 'TOTP_INVALIDO' }, { status: 401, statusText: 'Unauthorized' });
    await expect(peticion).rejects.toMatchObject({ status: 401 });
    expect(limpiar).not.toHaveBeenCalled();
    expect(navegar).not.toHaveBeenCalled();
  });

  it('un 401 NO_AUTENTICADO en la firma sí lleva al login', async () => {
    const peticion = firstValueFrom(http.post('/api/v1/operaciones/firmas', {}));
    backend
      .expectOne('/api/v1/operaciones/firmas')
      .flush({ codigo: 'NO_AUTENTICADO' }, { status: 401, statusText: 'Unauthorized' });
    await expect(peticion).rejects.toMatchObject({ status: 401 });
    expect(navegar).toHaveBeenCalledWith(['/login']);
  });

  it('otros errores no redirigen', async () => {
    const peticion = firstValueFrom(http.get('/api/v1/salud'));
    backend.expectOne('/api/v1/salud').flush({}, { status: 503, statusText: 'Unavailable' });
    await expect(peticion).rejects.toMatchObject({ status: 503 });
    expect(navegar).not.toHaveBeenCalled();
  });

  it('genera un UUID v4 aunque randomUUID no exista (HTTP fuera de localhost)', () => {
    const sinRandomUuid = { getRandomValues: crypto.getRandomValues.bind(crypto) };
    const id = nuevoCorrelationId(sinRandomUuid);
    expect(id).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(nuevoCorrelationId(sinRandomUuid)).not.toBe(id);
  });
});
