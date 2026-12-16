import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConsultaService } from './consulta.service';

describe('ConsultaService · anular (spec HU-07)', () => {
  it('hace POST /api/v1/operaciones/{id}/anulacion sin cuerpo y devuelve la operación', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const servicio = TestBed.inject(ConsultaService);
    const http = TestBed.inject(HttpTestingController);
    const id = '0e000000-0000-4000-8000-000000000001';
    let respuesta: unknown;

    servicio.anular(id).subscribe((r) => (respuesta = r));

    const req = http.expectOne(`/api/v1/operaciones/${id}/anulacion`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    req.flush({ id, numero: 1010, estado: 'ANULADA', estadoCargo: 'SIN_CARGO' });
    expect(respuesta).toEqual({ id, numero: 1010, estado: 'ANULADA', estadoCargo: 'SIN_CARGO' });
    http.verify();
  });
});
