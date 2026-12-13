import { KeyValuePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatCardModule } from '@angular/material/card';
import { SaludService } from '../../core/salud/salud.service';

/** Pantalla inicial del scaffold: muestra que frontend → BFF → microservicios están conectados. */
@Component({
  selector: 'app-inicio',
  imports: [MatCardModule, KeyValuePipe],
  templateUrl: './inicio.html',
  styleUrl: './inicio.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Inicio {
  protected readonly salud = toSignal(inject(SaludService).consultar());
}
