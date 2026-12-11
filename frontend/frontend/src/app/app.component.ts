import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

interface InfoUtilidade {
  titulo: string;
  descricao: string;
}

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.component.html',
  styleUrl: './app.component.css'
})
export class AppComponent {
  sidebarRecolhida = false;
  grupoServicosAberto = true;
  mensagemUtilidade: InfoUtilidade | null = null;

  private readonly detalhesUtilidades: Record<string, string> = {
    'Guias de Encaminhamento':
      'Área reservada para acompanhamento de guias, prazos de utilização e consultas com OCS.',
    'Marcação de Consulta':
      'Área reservada para fluxo de agendamento, orientações aos beneficiários e retorno de OCS.',
    'Fale Conosco':
      'Canal rápido para orientações ao beneficiário, dúvidas de atendimento e contato administrativo.',
    'Acesso / Login':
      'Estrutura preparada para autenticação de usuários e perfis de acesso na próxima etapa.'
  };

  alternarSidebar(): void {
    this.sidebarRecolhida = !this.sidebarRecolhida;
  }

  alternarGrupoServicos(): void {
    if (this.sidebarRecolhida) {
      this.sidebarRecolhida = false;
      this.grupoServicosAberto = true;
      return;
    }
    this.grupoServicosAberto = !this.grupoServicosAberto;
  }

  selecionarUtilidade(titulo: string): void {
    this.mensagemUtilidade = {
      titulo,
      descricao:
        this.detalhesUtilidades[titulo] ??
        'Funcionalidade em preparação para as próximas etapas.'
    };
  }
}