import { Routes } from '@angular/router';

import { DashboardComponent } from './pages/dashboard/dashboard.component';
import { FornecedoresComponent } from './pages/fornecedores/fornecedores.component';
import { FornecedorFormComponent } from './pages/fornecedor-form/fornecedor-form.component';
import { RessarcimentoComponent } from './pages/ressarcimento/ressarcimento.component';
import { ContratosComponent } from './pages/contratos/contratos.component';
import { CertidoesComponent } from './pages/certidoes/certidoes.component';

export const routes: Routes = [
  {
    path: '',
    component: DashboardComponent
  },
  {
    path: 'ressarcimento',
    component: RessarcimentoComponent
  },
  {
    path: 'contratos',
    component: ContratosComponent
  },
  {
    path: 'certidoes',
    component: CertidoesComponent
  },
  {
    path: 'fornecedores',
    component: FornecedoresComponent
  },
  {
    path: 'fornecedores/novo',
    component: FornecedorFormComponent
  },
  {
    path: 'teste',
    component: FornecedorFormComponent
  }
];