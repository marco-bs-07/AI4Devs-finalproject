import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { SesionService } from '../../../core/auth/sesion.service';
import { rutValidator } from '../../../shared/validators/rut.validator';

/** HU-01: inicio de sesión con RUT y contraseña. */
@Component({
  selector: 'app-login',
  imports: [
    ReactiveFormsModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatButtonModule,
  ],
  templateUrl: './login.html',
  styleUrl: './login.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Login {
  private readonly sesion = inject(SesionService);
  private readonly router = inject(Router);

  protected readonly form = inject(NonNullableFormBuilder).group({
    rut: ['', [Validators.required, rutValidator]],
    password: ['', [Validators.required]],
  });
  protected readonly error = signal<string | null>(null);
  protected readonly enviando = signal(false);

  protected ingresar(): void {
    if (this.form.invalid || this.enviando()) return;
    this.error.set(null);
    this.enviando.set(true);
    const { rut, password } = this.form.getRawValue();
    this.sesion.login(rut, password).subscribe({
      next: () => void this.router.navigateByUrl('/'),
      error: (e: unknown) => {
        this.enviando.set(false);
        this.error.set(mensajeDeError(e));
      },
    });
  }
}

function mensajeDeError(e: unknown): string {
  if (e instanceof HttpErrorResponse) {
    if (e.status === 401) return 'RUT o contraseña incorrectos';
    if (e.status === 403 && e.error?.detail) return e.error.detail as string;
    if (e.status === 400) return 'Revise los datos ingresados';
  }
  return 'No fue posible conectar con el portal. Intente nuevamente.';
}
