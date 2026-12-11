import { CommonModule, CurrencyPipe } from '@angular/common';
import { Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

export type ModalidadeRessarcimento = 'AUTORIZACAO_PREVIA' | 'URGENCIA';

export type ChaveDocumento =
  | 'requerimento'
  | 'docsPessoais'
  | 'autorizacao5Rm'
  | 'relatorioMedico'
  | 'notaFiscal'
  | 'declaracoes';

export interface RequerimentoRessarcimento {
  id: number;
  nup: string;
  beneficiario: string;
  precCp: string;
  modalidade: ModalidadeRessarcimento;
  valorSolicitado: number;
  situacao: string;
  observacoes: string;
  anexos: Partial<Record<ChaveDocumento, File>>;
}

interface SlotDocumento {
  ordem: number;
  chave: ChaveDocumento;
  titulo: string;
  apenasPrevia?: boolean;
}

@Component({
  selector: 'app-ressarcimento',
  imports: [CommonModule, CurrencyPipe, FormsModule, RouterLink],
  templateUrl: './ressarcimento.component.html',
  styleUrl: './ressarcimento.component.css'
})
export class RessarcimentoComponent {
  filtroModalidade: 'TODOS' | ModalidadeRessarcimento = 'TODOS';
  termoBusca = '';
  mensagemStatus = '';

  requerimentos: RequerimentoRessarcimento[] = [];

  modalAberto = false;
  editandoId: number | null = null;

  form: Omit<RequerimentoRessarcimento, 'id'> = this.criarFormVazio();

  private readonly todosSlots: SlotDocumento[] = [
    { ordem: 1, chave: 'requerimento', titulo: 'Requerimento Assinado' },
    { ordem: 2, chave: 'docsPessoais', titulo: 'Documentos Pessoais (Identidade / Prec-CP)' },
    { ordem: 3, chave: 'autorizacao5Rm', titulo: 'Autorização Prévia (5ª RM)', apenasPrevia: true },
    { ordem: 4, chave: 'relatorioMedico', titulo: 'Relatório / Laudo Médico' },
    { ordem: 5, chave: 'notaFiscal', titulo: 'Nota Fiscal / Recibo' },
    { ordem: 6, chave: 'declaracoes', titulo: 'Declarações e Comprovantes' }
  ];

  get slotsVisiveis(): SlotDocumento[] {
    return this.todosSlots
      .filter((s) => !s.apenasPrevia || this.form.modalidade === 'AUTORIZACAO_PREVIA')
      .map((s, idx) => ({ ...s, ordem: idx + 1 }));
  }

  get requerimentosFiltrados(): RequerimentoRessarcimento[] {
    const termo = this.termoBusca.trim().toLowerCase();
    return this.requerimentos.filter((r) => {
      const bateModalidade =
        this.filtroModalidade === 'TODOS' || r.modalidade === this.filtroModalidade;
      const bateTexto =
        !termo ||
        r.beneficiario.toLowerCase().includes(termo) ||
        r.nup.toLowerCase().includes(termo) ||
        r.precCp.toLowerCase().includes(termo) ||
        r.situacao.toLowerCase().includes(termo);
      return bateModalidade && bateTexto;
    });
  }

  get totalAutorizacaoPrevia(): number {
    return this.requerimentos.filter((r) => r.modalidade === 'AUTORIZACAO_PREVIA').length;
  }

  get totalUrgencia(): number {
    return this.requerimentos.filter((r) => r.modalidade === 'URGENCIA').length;
  }

  get valorTotalGeral(): number {
    return this.requerimentos.reduce((acc, r) => acc + (Number(r.valorSolicitado) || 0), 0);
  }

  get valorAutorizacaoPrevia(): number {
    return this.requerimentos
      .filter((r) => r.modalidade === 'AUTORIZACAO_PREVIA')
      .reduce((acc, r) => acc + (Number(r.valorSolicitado) || 0), 0);
  }

  get valorUrgencia(): number {
    return this.requerimentos
      .filter((r) => r.modalidade === 'URGENCIA')
      .reduce((acc, r) => acc + (Number(r.valorSolicitado) || 0), 0);
  }

  get totalPendentesDoc(): number {
    return this.requerimentos.filter((r) => this.contarAnexos(r) < this.totalDocsObrigatorios(r)).length;
  }

  abrirModalNovo(): void {
    this.editandoId = null;
    this.form = this.criarFormVazio();
    this.modalAberto = true;
  }

  editarRequerimento(req: RequerimentoRessarcimento): void {
    this.editandoId = req.id;
    this.form = {
      nup: req.nup,
      beneficiario: req.beneficiario,
      precCp: req.precCp,
      modalidade: req.modalidade,
      valorSolicitado: req.valorSolicitado,
      situacao: req.situacao,
      observacoes: req.observacoes,
      anexos: { ...req.anexos }
    };
    this.modalAberto = true;
  }

  fecharModal(): void {
    this.modalAberto = false;
  }

  onSelecionarArquivo(chave: ChaveDocumento, event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (file) {
      this.form.anexos = { ...this.form.anexos, [chave]: file };
    }
  }

  salvarRequerimento(): void {
    if (!this.form.beneficiario.trim()) return;

    if (this.editandoId !== null) {
      this.requerimentos = this.requerimentos.map((r) =>
        r.id === this.editandoId ? { id: this.editandoId, ...this.form } : r
      );
      this.mensagemStatus = `Processo de ${this.form.beneficiario} atualizado.`;
    } else {
      const novo: RequerimentoRessarcimento = {
        id: Date.now(),
        ...this.form
      };
      this.requerimentos = [novo, ...this.requerimentos];
      this.mensagemStatus = `Requerimento de ${novo.beneficiario} adicionado ao painel.`;
    }

    this.fecharModal();
  }

  contarAnexos(req: RequerimentoRessarcimento): number {
    return Object.values(req.anexos).filter(Boolean).length;
  }

  totalDocsObrigatorios(req: RequerimentoRessarcimento): number {
    return req.modalidade === 'AUTORIZACAO_PREVIA' ? 6 : 5;
  }

  gerarDossiePdf(req: RequerimentoRessarcimento): void {
    const arquivosOrdenados = this.todosSlots
      .map((s) => req.anexos[s.chave])
      .filter((f): f is File => !!f);

    this.mensagemStatus = `Pronto para consolidar ${arquivosOrdenados.length} documento(s) de ${req.beneficiario} em um PDF único (próximo passo: ligar ao endpoint PDFBox no Spring Boot).`;
  }

  private criarFormVazio(): Omit<RequerimentoRessarcimento, 'id'> {
    return {
      nup: '',
      beneficiario: '',
      precCp: '',
      modalidade: 'AUTORIZACAO_PREVIA',
      valorSolicitado: 0,
      situacao: 'Recebido / Conferência',
      observacoes: '',
      anexos: {}
    };
  }
}