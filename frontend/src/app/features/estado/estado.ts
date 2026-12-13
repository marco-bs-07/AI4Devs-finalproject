import { KeyValuePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatCardModule } from '@angular/material/card';
import { SaludService } from '../../core/salud/salud.service';

/** Estado de la plataforma (requiere sesión): muestra que frontend → BFF → microservicios están conectados. */
@Component({
  selector: 'app-estado',
  imports: [MatCardModule, KeyValuePipe],
  templateUrl: './estado.html',
  styleUrl: './estado.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Estado {
  protected readonly salud = toSignal(inject(SaludService).consultar());
}
