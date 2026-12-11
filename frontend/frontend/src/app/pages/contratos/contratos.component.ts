import { CommonModule, CurrencyPipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';

export type SituacaoVigencia = 'VIGENTE' | 'A_VENCER' | 'VENCIDO' | 'SEM_VIGENCIA';

export interface ContratoOcs {
  id?: number | string;
  numeroOcs: string;
  numeroContrato: string;
  nome: string;
  cnpj: string;
  nup: string;
  especialidade: string;
  email: string;
  telefone: string;
  ativa: boolean;
  dataInicioVigencia: string;
  dataFimVigencia: string;
  fiscalTitular: string;
  fiscalSubstituto: string;
  observacoes: string;
}

interface ContratoApiRaw {
  id?: number | string;
  nome?: string | null;
  numeroOcs?: string | null;
  numeroContrato?: string | null;
  cnpj?: string | null;
  nup?: string | null;
  especialidade?: string | null;
  email?: string | null;
  telefone?: string | null;
  ativa?: boolean;
  dataInicioVigencia?: string | null;
  dataFimVigencia?: string | null;
  fiscalTitular?: string | null;
  fiscalSubstituto?: string | null;
  observacoes?: string | null;
}

@Component({
  selector: 'app-contratos',
  imports: [CommonModule, CurrencyPipe, FormsModule, RouterLink],
  templateUrl: './contratos.component.html',
  styleUrl: './contratos.component.css'
})
export class ContratosComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = 'http://localhost:8080/api';

  contratos: ContratoOcs[] = [];
  filtroVigencia: 'TODOS' | SituacaoVigencia = 'TODOS';
  filtroEspecialidade = 'TODAS';
  termoBusca = '';

  carregando = false;
  mensagemStatus = '';
  erroStatus = '';

  modalAberto = false;
  contratoSelecionadoId: number | string | null = null;
  form: ContratoOcs = this.criarFormVazio();

  ngOnInit(): void {
    this.carregarContratos();
  }

  get especialidadesDisponiveis(): string[] {
    const setEsp = new Set<string>();
    for (const c of this.contratos) {
      if (c.especialidade && c.especialidade.trim()) {
        setEsp.add(c.especialidade.trim().toUpperCase());
      }
    }
    return Array.from(setEsp).sort((a, b) => a.localeCompare(b, 'pt-BR'));
  }

  get contratosFiltrados(): ContratoOcs[] {
    const termo = this.termoBusca.trim().toLowerCase();

    return this.contratos.filter((c) => {
      const situacao = this.obterSituacaoVigencia(c);
      const bateVigencia =
        this.filtroVigencia === 'TODOS' || situacao === this.filtroVigencia;

      const bateEspecialidade =
        this.filtroEspecialidade === 'TODAS' ||
        (c.especialidade ?? '').toUpperCase() === this.filtroEspecialidade;

      const bateTexto =
        !termo ||
        c.nome.toLowerCase().includes(termo) ||
        c.numeroOcs.toLowerCase().includes(termo) ||
        c.numeroContrato.toLowerCase().includes(termo) ||
        c.cnpj.toLowerCase().includes(termo) ||
        c.nup.toLowerCase().includes(termo) ||
        c.especialidade.toLowerCase().includes(termo) ||
        c.email.toLowerCase().includes(termo) ||
        c.telefone.toLowerCase().includes(termo) ||
        c.fiscalTitular.toLowerCase().includes(termo) ||
        c.fiscalSubstituto.toLowerCase().includes(termo);

      return bateVigencia && bateEspecialidade && bateTexto;
    });
  }

  get totalContratos(): number {
    return this.contratos.length;
  }

  get totalAtivos(): number {
    return this.contratos.filter((c) => c.ativa).length;
  }

  get totalVigentes(): number {
    return this.contratos.filter((c) => this.obterSituacaoVigencia(c) === 'VIGENTE').length;
  }

  get totalAVencer(): number {
    return this.contratos.filter((c) => this.obterSituacaoVigencia(c) === 'A_VENCER').length;
  }

  get totalVencidos(): number {
    return this.contratos.filter((c) => this.obterSituacaoVigencia(c) === 'VENCIDO').length;
  }

  get totalDadosIncompletos(): number {
    return this.contratos.filter((c) => this.pendenciasDoContrato(c).length > 0).length;
  }

  carregarContratos(): void {
    this.carregando = true;
    this.erroStatus = '';

    this.http
      .get<ContratoApiRaw[]>(`${this.apiUrl}/ocs`)
      .pipe(catchError(() => of([] as ContratoApiRaw[])))
      .subscribe({
        next: (lista) => {
          this.contratos = this.normalizarListaContratos(Array.isArray(lista) ? lista : []);
          this.carregando = false;
        },
        error: () => {
          this.carregando = false;
          this.erroStatus = 'Não foi possível carregar os contratos da API.';
        }
      });
  }

  abrirModalNovo(): void {
    this.contratoSelecionadoId = null;
    this.form = this.criarFormVazio();
    this.modalAberto = true;
  }

  editarContrato(contrato: ContratoOcs): void {
    this.contratoSelecionadoId = contrato.id ?? null;
    this.form = { ...contrato };
    this.modalAberto = true;
  }

  fecharModal(): void {
    this.modalAberto = false;
  }

  salvarContrato(): void {
    if (!this.form.nome.trim()) return;

    const registroLimpo: ContratoOcs = {
      ...this.form,
      id: this.contratoSelecionadoId ?? Date.now(),
      nome: this.form.nome.trim(),
      numeroOcs: this.form.numeroOcs.trim(),
      numeroContrato: this.form.numeroContrato.trim(),
      cnpj: this.form.cnpj.trim(),
      nup: this.form.nup.trim(),
      especialidade: (this.form.especialidade || 'GERAL').trim().toUpperCase(),
      email: this.form.email.trim(),
      telefone: this.form.telefone.trim(),
      fiscalTitular: this.form.fiscalTitular.trim(),
      fiscalSubstituto: this.form.fiscalSubstituto.trim(),
      observacoes: this.form.observacoes.trim()
    };

    if (this.contratoSelecionadoId !== null) {
      this.contratos = this.contratos.map((item) =>
        item.id === this.contratoSelecionadoId ? registroLimpo : item
      );
      this.mensagemStatus = `Dados do contrato de ${registroLimpo.nome} atualizados.`;
    } else {
      this.contratos = [registroLimpo, ...this.contratos];
      this.mensagemStatus = `Contrato de ${registroLimpo.nome} adicionado.`;
    }

    this.fecharModal();
  }

  obterSituacaoVigencia(contrato: ContratoOcs): SituacaoVigencia {
    if (!contrato.dataFimVigencia) {
      return 'SEM_VIGENCIA';
    }

    const hoje = new Date();
    hoje.setHours(0, 0, 0, 0);

    const fim = this.parseDataIsoLocal(contrato.dataFimVigencia);
    if (!fim) {
      return 'SEM_VIGENCIA';
    }

    const diffDias = Math.ceil((fim.getTime() - hoje.getTime()) / (1000 * 60 * 60 * 24));

    if (diffDias < 0) return 'VENCIDO';
    if (diffDias <= 60) return 'A_VENCER';
    return 'VIGENTE';
  }

  rotuloSituacaoVigencia(contrato: ContratoOcs): string {
    const situacao = this.obterSituacaoVigencia(contrato);
    if (situacao === 'VIGENTE') return 'Vigente';
    if (situacao === 'A_VENCER') return 'A Vencer (≤ 60d)';
    if (situacao === 'VENCIDO') return 'Vencido';
    return 'Vigência não informada';
  }

  pendenciasDoContrato(contrato: ContratoOcs): string[] {
    const pendencias: string[] = [];
    if (!contrato.dataInicioVigencia || !contrato.dataFimVigencia) {
      pendencias.push('Vigência');
    }
    if (!contrato.fiscalTitular.trim()) {
      pendencias.push('Fiscal Titular');
    }
    if (!contrato.fiscalSubstituto.trim()) {
      pendencias.push('Fiscal Substituto');
    }
    if (!contrato.telefone.trim()) {
      pendencias.push('Telefone');
    }
    if (!contrato.email.trim()) {
      pendencias.push('E-mail');
    }
    return pendencias;
  }

  formatarCnpj(cnpj?: string | null): string {
    if (!cnpj) return '—';
    const digitos = cnpj.replace(/\D/g, '');
    if (digitos.length !== 14) return cnpj;
    return `${digitos.slice(0, 2)}.${digitos.slice(2, 5)}.${digitos.slice(5, 8)}/${digitos.slice(8, 12)}-${digitos.slice(12)}`;
  }

  private resolverCnpjENup(
    cnpjRaw?: string | null,
    nupRaw?: string | null
  ): { cnpj: string; nup: string } {
    const textoCnpj = (cnpjRaw ?? '').trim();
    const digitosCnpj = textoCnpj.replace(/\D/g, '');

    const textoNup = (nupRaw ?? '').trim();
    const digitosNup = textoNup.replace(/\D/g, '');

    let cnpjResolvido = '';
    let nupResolvido = '';

    if (digitosCnpj.length === 14) {
      cnpjResolvido = digitosCnpj;
    } else if (digitosCnpj.length >= 15) {
      nupResolvido = digitosCnpj;
    } else if (textoCnpj && textoCnpj !== '-' && textoCnpj !== '—') {
      cnpjResolvido = textoCnpj;
    }

    if (digitosNup.length === 14 && !cnpjResolvido) {
      cnpjResolvido = digitosNup;
    } else if (digitosNup.length >= 15 && !nupResolvido) {
      nupResolvido = digitosNup;
    } else if (textoNup && textoNup !== '-' && textoNup !== '—' && !nupResolvido) {
      nupResolvido = textoNup;
    }

    return { cnpj: cnpjResolvido, nup: nupResolvido };
  }

  private normalizarListaContratos(listaBruta: ContratoApiRaw[]): ContratoOcs[] {
    const mapa = new Map<string, ContratoOcs>();

    listaBruta.forEach((item, idx) => {
      const nome = (item.nome ?? '').trim();
      const numOcs = (item.numeroOcs ?? '').trim();

      if ((!nome || nome === '-' || nome === '—') && (!numOcs || numOcs === '-' || numOcs === '—')) {
        return;
      }

      if (/^\d{1,2}\/\d{4}$/.test(nome) && !numOcs) {
        return;
      }

      const chave = (numOcs || nome).toUpperCase();
      if (mapa.has(chave)) return;

      const { cnpj, nup } = this.resolverCnpjENup(item.cnpj, item.nup);

      mapa.set(chave, {
        id: item.id ?? idx + 1,
        numeroOcs: numOcs,
        numeroContrato: (item.numeroContrato ?? '').trim(),
        nome: nome || `OCS ${numOcs}`,
        cnpj,
        nup,
        especialidade: this.limparEspecialidade(item.especialidade) ?? 'GERAL',
        email: this.limparEmail(item.email),
        telefone: (item.telefone ?? '').trim(),
        ativa: item.ativa !== false,
        dataInicioVigencia: (item.dataInicioVigencia ?? '').trim(),
        dataFimVigencia: (item.dataFimVigencia ?? '').trim(),
        fiscalTitular: (item.fiscalTitular ?? '').trim(),
        fiscalSubstituto: (item.fiscalSubstituto ?? '').trim(),
        observacoes: (item.observacoes ?? '').trim()
      });
    });

    return Array.from(mapa.values());
  }

  private limparEspecialidade(valor?: string | null): string | null {
    if (!valor) return null;
    const t = valor.trim().toUpperCase();
    if (
      !t ||
      t === '-' ||
      t === '—' ||
      t === 'NÃO INFORMADA' ||
      t === 'NAO INFORMADA' ||
      /^\d{4,6}\.\d{4,8}\/\d{4}-\d{2}$/.test(t) ||
      /^\d{1,2}\/\d{4}$/.test(t)
    ) {
      return null;
    }
    return t;
  }

  private limparEmail(email?: string | null): string {
    if (!email) return '';
    const limpo = email.trim();
    return limpo === '-' || limpo === '—' ? '' : limpo;
  }

  private parseDataIsoLocal(dataStr: string): Date | null {
    const partes = dataStr.split('-');
    if (partes.length !== 3) return null;
    const ano = Number(partes[0]);
    const mes = Number(partes[1]) - 1;
    const dia = Number(partes[2]);
    const data = new Date(ano, mes, dia);
    return Number.isNaN(data.getTime()) ? null : data;
  }

  private criarFormVazio(): ContratoOcs {
    return {
      numeroOcs: '',
      numeroContrato: '',
      nome: '',
      cnpj: '',
      nup: '',
      especialidade: 'GERAL',
      email: '',
      telefone: '',
      ativa: true,
      dataInicioVigencia: '',
      dataFimVigencia: '',
      fiscalTitular: '',
      fiscalSubstituto: '',
      observacoes: ''
    };
  }
}