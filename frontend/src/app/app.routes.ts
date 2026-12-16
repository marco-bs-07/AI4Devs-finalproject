import type { Routes } from '@angular/router';
import { apoderadoGuard, funcionalidadGuard, invitadoGuard, sesionGuard } from './core/auth/guards';

const enConstruccion = () =>
  import('./features/en-construccion/en-construccion').then((m) => m.EnConstruccion);

export const routes: Routes = [
  {
    path: 'login',
    canActivate: [invitadoGuard],
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: '',
    canActivate: [sesionGuard],
    loadComponent: () => import('./core/layout/layout').then((m) => m.Layout),
    children: [
      { path: '', loadComponent: () => import('./features/inicio/inicio').then((m) => m.Inicio) },
      {
        path: 'registro',
        canActivate: [funcionalidadGuard('REGISTRAR')],
        loadComponent: () => import('./features/registro/registro').then((m) => m.Registro),
      },
      {
        path: 'firma',
        canActivate: [funcionalidadGuard('FIRMAR'), apoderadoGuard],
        loadComponent: () => import('./features/firma/bandeja-firma').then((m) => m.BandejaFirma),
      },
      {
        path: 'liberacion',
        canActivate: [funcionalidadGuard('LIBERAR')],
        loadComponent: () =>
          import('./features/liberacion/bandeja-liberacion').then((m) => m.BandejaLiberacion),
      },
      {
        path: 'consulta',
        canActivate: [funcionalidadGuard('CONSULTAR')],
        loadComponent: () =>
          import('./features/consulta/consulta-operaciones').then((m) => m.ConsultaOperaciones),
      },
      {
        path: 'consulta/:id',
        canActivate: [funcionalidadGuard('CONSULTAR')],
        loadComponent: () =>
          import('./features/consulta/detalle-operacion').then((m) => m.DetalleOperacion),
      },
      {
        path: 'token-virtual',
        canActivate: [apoderadoGuard],
        loadComponent: () =>
          import('./features/token-virtual/token-virtual').then((m) => m.TokenVirtual),
      },
      {
        path: 'estado',
        loadComponent: () => import('./features/estado/estado').then((m) => m.Estado),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
