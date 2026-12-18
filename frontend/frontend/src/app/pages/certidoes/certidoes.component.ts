import { CommonModule } from '@angular/common';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';

export type TipoCertidaoMensal = 'SICAF' | 'CADIN' | 'TCU_CONSOLIDADA';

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

export interface CertidaoSalvaApi {
  id: number;
  cnpj: string;
  razaoSocial?: string | null;
  numeroNe?: string | null;
  categoria?: string | null;
  situacao?: string | null;
  dataEmissao?: string | null;
  dataValidade?: string | null;
  observacao?: string | null;
  caminhoArquivoPdf?: string | null;
}

export interface StatusSessaoSicafApi {
  ativa?: boolean;
  ativo?: boolean;
  userAgent?: string | null;
  atualizadoEm?: string | null;
}

interface OcsApiRaw {
  id?: number | string;
  nome?: string | null;
  numeroOcs?: string | null;
  numeroContrato?: string | null;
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

  private readonly totalCertidoesPacote = 3;

  itens: OcsCertidoesItem[] = [];
  termoBusca = '';
  filtroSituacao: 'TODOS' | 'PENDENTES' | 'EMITIDAS' | 'SELECIONADOS' = 'TODOS';

  carregando = false;
  processandoLote = false;
  mensagemStatus = '';
  erroStatus = '';

  // Controle de sessão autenticada do SICAF no backend
  sessaoSicafAtiva = false;
  sessaoSicafAtualizadaEm = '';
  cookieSicafInput = '';
  userAgentSicafInput = '';
  salvandoSessaoSicaf = false;

  // Modal / painel de certidões já emitidas da OCS selecionada
  modalOcsAberto = false;
  ocsSelecionadaModal: OcsCertidoesItem | null = null;
  certidoesHistoricoModal: CertidaoSalvaApi[] = [];
  carregandoHistorico = false;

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
      detalhe: 'TCU, CEIS, CNEP e CNJ/CNIA (já incluídos no PDF)'
    }
  ];

  ngOnInit(): void {
    this.carregarCnpjs();
    this.consultarStatusSessaoSicaf();
  }

  get itensFiltrados(): OcsCertidoesItem[] {
    const termo = this.termoBusca.trim().toLowerCase();

    return this.itens.filter((item) => {
      const bateFiltro =
        this.filtroSituacao === 'TODOS' ||
        (this.filtroSituacao === 'SELECIONADOS' && item.selecionado) ||
        (this.filtroSituacao === 'EMITIDAS' && this.contarEmitidas(item) === this.totalCertidoesPacote) ||
        (this.filtroSituacao === 'PENDENTES' && this.contarEmitidas(item) < this.totalCertidoesPacote);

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
    return this.itens.filter((i) => this.contarEmitidas(i) === this.totalCertidoesPacote).length;
  }

  get totalPacotesPendentes(): number {
    return this.itens.filter((i) => this.contarEmitidas(i) < this.totalCertidoesPacote).length;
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

  consultarStatusSessaoSicaf(): void {
    this.http
      .get<StatusSessaoSicafApi>(`${this.apiUrl}/certidoes/sicaf/sessao`)
      .pipe(catchError(() => of(null)))
      .subscribe({
        next: (status) => {
          if (!status) return;
          this.sessaoSicafAtiva = Boolean(status.ativa ?? status.ativo);
          this.sessaoSicafAtualizadaEm = status.atualizadoEm
            ? this.formatarDataHoraIso(status.atualizadoEm)
            : '';
          if (status.userAgent && !this.userAgentSicafInput.trim()) {
            this.userAgentSicafInput = status.userAgent;
          }
        }
      });
  }

  salvarSessaoSicaf(): void {
    this.erroStatus = '';
    this.mensagemStatus = '';

    const cookieLimpo = this.cookieSicafInput.replace(/^cookie:\s*/i, '').trim();
    if (!cookieLimpo) {
      this.erroStatus = 'Informe o Cookie da sessão ativa do SICAF antes de salvar.';
      return;
    }

    this.salvandoSessaoSicaf = true;
    const payload: { cookie: string; userAgent?: string } = { cookie: cookieLimpo };
    if (this.userAgentSicafInput.trim()) {
      payload.userAgent = this.userAgentSicafInput.trim();
    }

    this.http
      .put<StatusSessaoSicafApi>(`${this.apiUrl}/certidoes/sicaf/sessao`, payload)
      .subscribe({
        next: (res) => {
          this.salvandoSessaoSicaf = false;
          this.sessaoSicafAtiva = Boolean(res?.ativa ?? res?.ativo ?? true);
          this.sessaoSicafAtualizadaEm = res?.atualizadoEm
            ? this.formatarDataHoraIso(res.atualizadoEm)
            : this.formatarDataHoraAtual();
          this.mensagemStatus = 'Sessão do SICAF carregada com sucesso.';
        },
        error: (err) => {
          this.salvandoSessaoSicaf = false;
          this.sessaoSicafAtiva = false;
          this.erroStatus =
            err?.error?.message || 'Não foi possível carregar a sessão do SICAF.';
        }
      });
  }

  abrirDetalhesOcs(item: OcsCertidoesItem): void {
    this.ocsSelecionadaModal = item;
    this.certidoesHistoricoModal = [];
    this.modalOcsAberto = true;

    if (!item.cnpjLimpo || item.cnpjLimpo.length !== 14) {
      this.carregandoHistorico = false;
      return;
    }

    this.carregandoHistorico = true;
    const params = new HttpParams().set('cnpj', item.cnpjLimpo);

    this.http
      .get<CertidaoSalvaApi[]>(`${this.apiUrl}/certidoes`, { params })
      .pipe(catchError(() => of([] as CertidaoSalvaApi[])))
      .subscribe({
        next: (lista) => {
          const ordenadas = (Array.isArray(lista) ? lista : []).sort((a, b) => {
            const dataA = a.dataEmissao ? new Date(a.dataEmissao).getTime() : 0;
            const dataB = b.dataEmissao ? new Date(b.dataEmissao).getTime() : 0;
            if (dataB !== dataA) return dataB - dataA;
            return (b.id ?? 0) - (a.id ?? 0);
          });
          this.certidoesHistoricoModal = ordenadas;

          this.atualizarResumoComHistorico(item, ordenadas, 'CONSOLIDADA_TCU', 'TCU_CONSOLIDADA');
          this.atualizarResumoComHistorico(item, ordenadas, 'SICAF', 'SICAF');

          this.carregandoHistorico = false;
        },
        error: () => {
          this.carregandoHistorico = false;
        }
      });
  }

  private atualizarResumoComHistorico(
    item: OcsCertidoesItem,
    ordenadas: CertidaoSalvaApi[],
    categoriaApi: string,
    tipoLocal: TipoCertidaoMensal
  ): void {
    if (item.certidoes[tipoLocal].ultimaEmissao) return;

    const maisRecente = ordenadas.find(
      (c) => String(c.categoria ?? '').toUpperCase() === categoriaApi
    );
    if (!maisRecente) return;

    const sit = String(maisRecente.situacao ?? '').toUpperCase();
    item.certidoes[tipoLocal] = {
      ...item.certidoes[tipoLocal],
      status:
        sit === 'COM_PENDENCIA' || sit === 'INDISPONIVEL' || sit === 'ERRO'
          ? 'ALERTA'
          : 'EMITIDA',
      ultimaEmissao: this.formatarDataHoraIso(maisRecente.dataEmissao)
    };
  }

  fecharDetalhesOcs(): void {
    this.modalOcsAberto = false;
    this.ocsSelecionadaModal = null;
    this.certidoesHistoricoModal = [];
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

    this.mensagemStatus = `Certidões (SICAF, CADIN e TCU Consolidada) geradas para ${item.nome} (${item.cnpj}).`;
  }

  gerarCertidaoIndividual(item: OcsCertidoesItem, tipo: TipoCertidaoMensal): void {
    this.erroStatus = '';
    this.mensagemStatus = '';

    if (tipo !== 'TCU_CONSOLIDADA' && tipo !== 'SICAF') {
      const agora = this.formatarDataHoraAtual();
      item.certidoes[tipo] = {
        ...item.certidoes[tipo],
        status: 'EMITIDA',
        ultimaEmissao: agora
      };
      this.mensagemStatus = `${item.certidoes[tipo].nomeCurto} gerada para ${item.nome} (${item.cnpj}).`;
      return;
    }

    if (!item.cnpjLimpo || item.cnpjLimpo.length !== 14) {
      this.erroStatus = `CNPJ inválido ou ausente para ${item.nome}.`;
      return;
    }

    if (item.certidoes[tipo].status === 'PROCESSANDO') {
      return;
    }

    item.certidoes[tipo] = {
      ...item.certidoes[tipo],
      status: 'PROCESSANDO'
    };

    let params = new HttpParams().set('cnpj', item.cnpjLimpo);
    const referenciaNe = item.numeroOcs || item.nup;
    if (referenciaNe) {
      params = params.set('numeroNe', referenciaNe);
    }

    const endpoint =
      tipo === 'SICAF'
        ? `${this.apiUrl}/certidoes/sicaf`
        : `${this.apiUrl}/certidoes/tcu`;

    this.http
      .post<CertidaoSalvaApi>(endpoint, null, { params })
      .subscribe({
        next: (res) => {
          const agora = this.formatarDataHoraAtual();
          const situacaoApi = String(res?.situacao ?? '').toUpperCase();
          const novoStatus: StatusCertidao =
            situacaoApi === 'COM_PENDENCIA' ||
            situacaoApi === 'INDISPONIVEL' ||
            situacaoApi === 'ERRO'
              ? 'ALERTA'
              : 'EMITIDA';

          item.certidoes[tipo] = {
            ...item.certidoes[tipo],
            status: novoStatus,
            ultimaEmissao: agora
          };

          if (tipo === 'SICAF') {
            this.sessaoSicafAtiva = true;
          }

          this.mensagemStatus = `${item.certidoes[tipo].nomeCurto} emitida para ${item.nome} (${item.cnpj}).`;

          if (this.modalOcsAberto && this.ocsSelecionadaModal?.cnpjLimpo === item.cnpjLimpo) {
            this.abrirDetalhesOcs(item);
          }
        },
        error: (err) => {
          item.certidoes[tipo] = {
            ...item.certidoes[tipo],
            status: 'PENDENTE'
          };
          if (tipo === 'SICAF' && err?.status === 422) {
            const msg = String(err?.error?.message ?? '').toLowerCase();
            if (msg.includes('sessão') || msg.includes('sessao') || msg.includes('cookie')) {
              this.sessaoSicafAtiva = false;
            }
          }
          this.erroStatus =
            err?.error?.message ||
            `Falha ao emitir ${item.certidoes[tipo].nomeCurto} para ${item.nome} (${item.cnpj}).`;
        }
      });
  }

  abrirPdfCertidao(certidaoId: number): void {
    this.http
      .get(`${this.apiUrl}/certidoes/${certidaoId}/pdf`, { responseType: 'blob' })
      .subscribe({
        next: (blob) => {
          const urlPdf = URL.createObjectURL(blob);
          window.open(urlPdf, '_blank');
          setTimeout(() => URL.revokeObjectURL(urlPdf), 60000);
        },
        error: () => {
          this.erroStatus = 'Não foi possível abrir o PDF no navegador.';
        }
      });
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
    this.mensagemStatus = `Geração coletiva concluída para ${alvo.length} CNPJ(s) (SICAF, CADIN e TCU Consolidada).`;
  }

  contarEmitidas(item: OcsCertidoesItem): number {
    return Object.values(item.certidoes).filter((c) => c.status === 'EMITIDA').length;
  }

  private resolverCnpjENup(
    cnpjRaw?: string | null,
    nupRaw?: string | null
  ): { cnpjLimpo: string; nup: string } {
    const textoCnpj = (cnpjRaw ?? '').trim();
    const digitosCnpj = textoCnpj.replace(/\D/g, '');

    const textoNup = (nupRaw ?? '').trim();
    const digitosNup = textoNup.replace(/\D/g, '');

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
    } else if (textoNup && textoNup !== '-' && textoNup !== '—' && !nupResolvido) {
      nupResolvido = textoNup;
    }

    return { cnpjLimpo, nup: nupResolvido };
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

  private normalizarCnpjs(listaBruta: OcsApiRaw[]): OcsCertidoesItem[] {
    const mapa = new Map<string, OcsCertidoesItem>();

    listaBruta.forEach((raw, idx) => {
      const nome = (raw.nome ?? '').trim();
      const numOcs = (raw.numeroOcs ?? '').trim();

      if ((!nome || nome === '-' || nome === '—') && (!numOcs || numOcs === '-' || numOcs === '—')) {
        return;
      }

      if (/^\d{1,2}\/\d{4}$/.test(nome) && !numOcs) {
        return;
      }

      const chave = (numOcs || nome).toUpperCase();
      if (mapa.has(chave)) return;

      const { cnpjLimpo, nup } = this.resolverCnpjENup(raw.cnpj, raw.nup);

      mapa.set(chave, {
        id: String(raw.id ?? idx + 1),
        numeroOcs: numOcs,
        nome: nome || `OCS ${numOcs}`,
        cnpj: cnpjLimpo ? this.formatarCnpj(cnpjLimpo) : 'CNPJ não informado',
        cnpjLimpo,
        nup,
        especialidade: this.limparEspecialidade(raw.especialidade) ?? 'GERAL',
        selecionado: false,
        certidoes: this.criarPacoteCertidoesPadrao()
      });
    });

    const chaveOrdem = (texto: string) =>
      texto
        .replace(/^[^a-zA-ZÀ-ÿ0-9]+/, '')
        .trim();

    return Array.from(mapa.values()).sort((a, b) =>
      chaveOrdem(a.nome).localeCompare(chaveOrdem(b.nome), 'pt', { sensitivity: 'base' })
    );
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
        descricao: 'Consulta Consolidada de Pessoa Jurídica (TCU, CEIS, CNEP e CNJ/CNIA)',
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

  private formatarDataHoraIso(dataIso?: string | null): string {
    if (!dataIso) return '';
    const data = new Date(dataIso);
    if (Number.isNaN(data.getTime())) return '';
    const dia = data.toLocaleDateString('pt-BR');
    const hora = data.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    return `${dia} ${hora}`;
  }

  private formatarDataHoraAtual(): string {
    const agora = new Date();
    const data = agora.toLocaleDateString('pt-BR');
    const hora = agora.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' });
    return `${data} ${hora}`;
  }
}