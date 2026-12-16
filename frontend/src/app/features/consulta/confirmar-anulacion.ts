import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { formatearMonto } from '../firma/bandeja-firma';

export interface DatosConfirmarAnulacion {
  numero: number;
  nombreBeneficiario: string;
  monto: number;
}

/**
 * Confirmación de la anulación (HU-07, E10). Devuelve true solo con "Anular"; "Cancelar", Esc o un clic fuera
 * cierran sin valor, y eso cuenta como cancelar.
 */
@Component({
  selector: 'app-confirmar-anulacion',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>¿Anular la operación N° {{ datos.numero }}?</h2>
    <mat-dialog-content>
      <p>{{ datos.nombreBeneficiario }} · {{ monto }}</p>
      <p id="aviso-anulacion">Esta acción no se puede deshacer.</p>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" [mat-dialog-close]="false">Cancelar</button>
      <button mat-flat-button type="button" class="anular" [mat-dialog-close]="true">Anular</button>
    </mat-dialog-actions>
  `,
  styles: `
    .anular {
      --mdc-filled-button-container-color: #b3261e;
      --mat-button-filled-container-color: #b3261e;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ConfirmarAnulacionDialog {
  protected readonly datos = inject<DatosConfirmarAnulacion>(MAT_DIALOG_DATA);
  protected readonly monto = formatearMonto(this.datos.monto);
}
