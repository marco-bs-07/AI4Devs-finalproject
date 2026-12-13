import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { SesionService } from '../../core/auth/sesion.service';

/** Inicio del portal autenticado. */
@Component({
  selector: 'app-inicio',
  template: `
    @if (sesion(); as s) {
      <h1>Hola, {{ s.usuario.nombre }}</h1>
      <p>
        Empresa activa: <strong>{{ s.empresaActiva.razonSocial }}</strong> ({{
          s.empresaActiva.tipo === 'APODERADO' ? 'Apoderado' : 'Delegado'
        }})
      </p>
      <p>Seleccione una opción del menú.</p>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Inicio {
  protected readonly sesion = inject(SesionService).sesion;
}
