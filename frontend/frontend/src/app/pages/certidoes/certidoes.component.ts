import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';

export type TipoCertidaoMensal = 'SICAF' | 'CADIN' | 'TCU_CONSOLIDADA' | 'CNJ_CNIA';

export type StatusCertidao = 'PENDENTE' | 'EMITIDA' | 'ALERTA' | 'PROCESSANDO';

export interface RegistroCertidao {
  tipo: TipoCertidaoMensal;
  nomeCurto: string;
  descricao: string;
  status: StatusCertidao;
  ultimaEmissao?: string;
}

export interface OcsCertidoesItem {
  id: string;
  numeroOcs: string;
  nome: string;
  cnpj: string;
  cnpjLimpo: string;
  nup: string;
  especialidade: string;
  selecionado: boolean;
  certidoes: Record<TipoCertidaoMensal, RegistroCertidao>;
}

interface OcsApiRaw {
  id?: number | string;
  nome?: string | null;
  numeroOcs?: string | null;
  cnpj?: string | null;
  nup?: string | null;
  especialidade?: string | null;
}

@Component({
  selector: 'app-certidoes',
  imports: [CommonModule, FormsModule, RouterLink],
  templateUrl: './certidoes.component.html',
  styleUrl: './certidoes.component.css'
})
export class CertidoesComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = 'http://localhost:8080/api';

  itens: OcsCertidoesItem[] = [];
  termoBusca = '';
  filtroSituacao: 'TODOS' | 'PENDENTES' | 'EMITIDAS' | 'SELECIONADOS' = 'TODOS';

  carregando = false;
  processandoLote = false;
  mensagemStatus = '';
  erroStatus = '';

  readonly definicoesCertidoes: {
    tipo: TipoCertidaoMensal;
    titulo: string;
    detalhe: string;
  }[] = [
    {
      tipo: 'SICAF',
      titulo: '1. SICAF',
      detalhe: 'Receita/PGFN, FGTS, CNDT, Estadual/Municipal e impedimentos'
    },
    {
      tipo: 'CADIN',
      titulo: '2. CADIN',
      detalhe: 'Cadastro Informativo de Créditos não Quitados'
    },
    {
      tipo: 'TCU_CONSOLIDADA',
      titulo: '3. Consolidada TCU',
      detalhe: 'TCU, CEIS (Inidôneas/Suspensas) e CNEP (Punidas)'
    },
    {
      tipo: 'CNJ_CNIA',
      titulo: '4. CNJ / CNIA',
      detalhe: 'Improbidade administrativa e inelegibilidade'
    }
  ];

  ngOnInit(): void {
    this.carregarCnpjs();
  }

  get itensFiltrados(): OcsCertidoesItem[] {
    const termo = this.termoBusca.trim().toLowerCase();

    return this.itens.filter((item) => {
      const bateFiltro =
        this.filtroSituacao === 'TODOS' ||
        (this.filtroSituacao === 'SELECIONADOS' && item.selecionado) ||
        (this.filtroSituacao === 'EMITIDAS' && this.contarEmitidas(item) === 4) ||
        (this.filtroSituacao === 'PENDENTES' && this.contarEmitidas(item) < 4);

      const bateTexto =
        !termo ||
        item.nome.toLowerCase().includes(termo) ||
        item.cnpj.toLowerCase().includes(termo) ||
        item.cnpjLimpo.includes(termo) ||
        item.nup.toLowerCase().includes(termo) ||
        item.numeroOcs.toLowerCase().includes(termo) ||
        item.especialidade.toLowerCase().includes(termo);

      return bateFiltro && bateTexto;
    });
  }

  get selecionados(): OcsCertidoesItem[] {
    return this.itens.filter((i) => i.selecionado);
  }

  get todosVisiveisSelecionados(): boolean {
    const visiveis = this.itensFiltrados;
    return visiveis.length > 0 && visiveis.every((i) => i.selecionado);
  }

  get totalCnpjs(): number {
    return this.itens.length;
  }

  get totalPacotesCompletos(): number {
    return this.itens.filter((i) => this.contarEmitidas(i) === 4).length;
  }

  get totalPacotesPendentes(): number {
    return this.itens.filter((i) => this.contarEmitidas(i) < 4).length;
  }

  carregarCnpjs(): void {
    this.carregando = true;
    this.erroStatus = '';

    this.http
      .get<OcsApiRaw[]>(`${this.apiUrl}/ocs`)
      .pipe(catchError(() => of([] as OcsApiRaw[])))
      .subscribe({
        next: (lista) => {
          this.itens = this.normalizarCnpjs(Array.isArray(lista) ? lista : []);
          this.carregando = false;
        },
        error: () => {
          this.carregando = false;
          this.erroStatus = 'Não foi possível carregar os CNPJs da base.';
        }
      });
  }

  alternarTodosVisiveis(): void {
    const marcar = !this.todosVisiveisSelecionados;
    for (const item of this.itensFiltrados) {
      item.selecionado = marcar;
    }
  }

  limparSelecao(): void {
    for (const item of this.itens) {
      item.selecionado = false;
    }
  }

  gerarTodasDaOcs(item: OcsCertidoesItem): void {
    this.erroStatus = '';
    const agora = this.formatarDataHoraAtual();

    (Object.keys(item.certidoes) as TipoCertidaoMensal[]).forEach((tipo) => {
      item.certidoes[tipo] = {
        ...item.certidoes[tipo],
        status: 'EMITIDA',
        ultimaEmissao: agora
      };
    });

    this.mensagemStatus = `Certidões (SICAF, CADIN, TCU Consolidada e CNJ/CNIA) geradas para ${item.nome} (${item.cnpj}).`;
  }

  gerarCertidaoIndividual(item: OcsCertidoesItem, tipo: TipoCertidaoMensal): void {
    this.erroStatus = '';
    const agora = this.formatarDataHoraAtual();

    item.certidoes[tipo] = {
      ...item.certidoes[tipo],
      status: 'EMITIDA',
      ultimaEmissao: agora
    };

    this.mensagemStatus = `${item.certidoes[tipo].nomeCurto} gerada para ${item.nome} (${item.cnpj}).`;
  }

  gerarEmLote(apenasSelecionados = true): void {
    const alvo = apenasSelecionados ? this.selecionados : this.itensFiltrados;

    if (alvo.length === 0) {
      this.erroStatus = 'Selecione ao menos um CNPJ na lista para gerar em lote.';
      return;
    }

    this.erroStatus = '';
    this.processandoLote = true;
    const agora = this.formatarDataHoraAtual();

    for (const item of alvo) {
      (Object.keys(item.certidoes) as TipoCertidaoMensal[]).forEach((tipo) => {
        item.certidoes[tipo] = {
          ...item.certidoes[tipo],
          status: 'EMITIDA',
          ultimaEmissao: agora
        };
      });
    }

    this.processandoLote = false;
    this.mensagemStatus = `Geração coletiva concluída para ${alvo.length} CNPJ(s) (SICAF, CADIN, TCU Consolidada e CNJ/CNIA).`;
  }

  contarEmitidas(item: OcsCertidoesItem): number {
    return Object.values(item.certidoes).filter((c) => c.status === 'EMITIDA').length;
  }

  private normalizarCnpjs(listaBruta: OcsApiRaw[]): OcsCertidoesItem[] {
    const mapa = new Map<string, OcsCertidoesItem>();

    listaBruta.forEach((raw, idx) => {
      const nomeLimpo = (raw.nome ?? '').trim();
      const numeroOcs = (raw.numeroOcs ?? '').trim();

      const nomePareceApenasCodigo =
        !nomeLimpo ||
        nomeLimpo === '-' ||
        nomeLimpo === '—' ||
        /^\d{1,4}\/\d{4}$/.test(nomeLimpo) ||
        /^\d{10,}$/.test(nomeLimpo.replace(/\D/g, ''));

      const campoCnpjTexto = (raw.cnpj ?? '').trim();
      const digitosCnpj = campoCnpjTexto.replace(/\D/g, '');

      const campoNupTexto = (raw.nup ?? '').trim();
      const digitosNup = campoNupTexto.replace(/\D/g, '');

      let cnpjLimpo = '';
      let nupResolvido = '';

      if (digitosCnpj.length === 14) {
        cnpjLimpo = digitosCnpj;
      } else if (digitosCnpj.length >= 15) {
        nupResolvido = digitosCnpj;
      }

      if (digitosNup.length === 14 && !cnpjLimpo) {
        cnpjLimpo = digitosNup;
      } else if (digitosNup.length >= 15 && !nupResolvido) {
        nupResolvido = digitosNup;
      } else if (digitosNup.length > 0 && !nupResolvido) {
        nupResolvido = campoNupTexto || digitosNup;
      }

      if (nomePareceApenasCodigo && !cnpjLimpo) {
        return;
      }

      const chave = cnpjLimpo || (numeroOcs || nomeLimpo).toUpperCase();
      if (!chave || mapa.has(chave)) return;

      mapa.set(chave, {
        id: String(raw.id ?? idx + 1),
        numeroOcs,
        nome: nomeLimpo || `OCS ${numeroOcs || idx + 1}`,
        cnpj: cnpjLimpo ? this.formatarCnpj(cnpjLimpo) : 'CNPJ não informado',
        cnpjLimpo,
        nup: nupResolvido,
        especialidade: (raw.especialidade ?? 'GERAL').trim().toUpperCase(),
        selecionado: false,
        certidoes: this.criarPacoteCertidoesPadrao()
      });
    });

    return Array.from(mapa.values());
  }

  private criarPacoteCertidoesPadrao(): Record<TipoCertidaoMensal, RegistroCertidao> {
    return {
      SICAF: {
        tipo: 'SICAF',
        nomeCurto: 'SICAF',
        descricao: 'Receita/PGFN, FGTS, CNDT, Estadual/Municipal e impedimentos',
        status: 'PENDENTE'
      },
      CADIN: {
        tipo: 'CADIN',
        nomeCurto: 'CADIN',
        descricao: 'Cadastro Informativo de Créditos não Quitados',
        status: 'PENDENTE'
      },
      TCU_CONSOLIDADA: {
        tipo: 'TCU_CONSOLIDADA',
        nomeCurto: 'TCU / CEIS / CNEP',
        descricao: 'Consulta Consolidada de Pessoa Jurídica (TCU, CEIS e CNEP)',
        status: 'PENDENTE'
      },
      CNJ_CNIA: {
        tipo: 'CNJ_CNIA',
        nomeCurto: 'CNJ / CNIA',
        descricao: 'Improbidade administrativa via Consulta Consolidada / CNJ',
        status: 'PENDENTE'
      }
    };
  }

  private formatarCnpj(cnpj?: string | null): string {
    if (!cnpj) return 'CNPJ não informado';
    const d = cnpj.replace(/\D/g, '');
    if (d.length !== 14) return 'CNPJ não informado';
    return `${d.slice(0, 2)}.${d.slice(2, 5)}.${d.slice(5, 8)}/${d.slice(8, 12)}-${d.slice(12)}`;
  }

  private formatarDataHoraAtual(): string {
    const agora = new Date();
    const data = agora.toLocaleDateString('pt-BR');
    const hora = agora.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    return `${data} ${hora}`;
  }
}