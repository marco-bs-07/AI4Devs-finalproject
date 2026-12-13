import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatListModule } from '@angular/material/list';
import { MatToolbarModule } from '@angular/material/toolbar';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { SesionService } from '../auth/sesion.service';
import { OPCIONES_MENU } from './menu';

/** Portal autenticado: cabecera (usuario, empresa activa, cerrar sesión) y menú perfilado. */
@Component({
  selector: 'app-layout',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatButtonModule,
    MatListModule,
  ],
  templateUrl: './layout.html',
  styleUrl: './layout.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Layout {
  private readonly sesionService = inject(SesionService);
  private readonly router = inject(Router);

  protected readonly sesion = this.sesionService.sesion;
  protected readonly opciones = computed(() => {
    const funcionalidades = this.sesion()?.empresaActiva.funcionalidades ?? [];
    return OPCIONES_MENU.filter((o) => funcionalidades.includes(o.funcionalidad));
  });

  protected async cerrarSesion(): Promise<void> {
    await this.sesionService.logout();
    await this.router.navigate(['/login']);
  }
}
