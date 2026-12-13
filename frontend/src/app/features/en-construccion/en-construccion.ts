import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** Página temporal para las opciones del menú cuya HU aún no se implementa (spec HU-01, decisión 3). */
@Component({
  selector: 'app-en-construccion',
  template: `
    <h1>{{ titulo() }}</h1>
    <p role="status">En construcción: esta funcionalidad estará disponible próximamente.</p>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EnConstruccion {
  readonly titulo = input('En construcción');
}
