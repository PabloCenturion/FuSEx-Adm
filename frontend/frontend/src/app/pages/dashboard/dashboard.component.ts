import { CommonModule, CurrencyPipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { Component, OnInit, inject } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { catchError, forkJoin, of } from 'rxjs';

export interface EmpenhoItem {
  id?: number;
  valor?: number | string | null;
  valorTotal?: number | string | null;
  valorUnitario?: number | string | null;
  possuiOrdemBancaria?: boolean;
  ordemBancaria?: string | null;
  numeroEmpenho?: string | null;
  numeroNfs?: string | null;
  nupProcesso?: string | null;
  empenhada?: boolean;
  mesReferencia?: string | null;
  mes_referencia?: string | null;
  mes?: string | null;
  competencia?: string | null;
  dataEmissao?: string | null;
  ano?: number | null;
  nomeOcs?: string | null;
  cnpj?: string | null;
  guia?: string | null;
}

export interface OcsItem {
  id?: number;
  nome?: string | null;
  numeroOcs?: string | null;
  cnpj?: string | null;
  nup?: string | null;
  especialidade?: string | null;
  email?: string | null;
  ativa?: boolean;
}

interface MesResumo {
  mes: string;
  total: number;
  quantidade: number;
  percentual: number;
}

interface EspecialidadeResumo {
  nome: string;
  quantidade: number;
  percentual: number;
  ocsNomes: string[];
}

@Component({
  selector: 'app-dashboard',
  imports: [CommonModule, CurrencyPipe, FormsModule, RouterLink],
  templateUrl: './dashboard.component.html',
  styleUrl: './dashboard.component.css'
})
export class DashboardComponent implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = 'http://localhost:8080/api';

  // KPIs principais
  totalEmpenhosValor = 0;
  totalLiquidadoValor = 0;
  totalALiquidarValor = 0;
  percentualLiquidado = 0;
  quantidadeEmpenhos = 0;
  empenhosComObCount = 0;

  ocsAtivasCount = 0;
  ocsComEmailCount = 0;
  contratosCount = 0;

  // Dados brutos e agrupamentos
  empenhos: EmpenhoItem[] = [];
  empenhosExibicao: Array<EmpenhoItem & { mesResolvido: string }> = [];
  ocsLista: OcsItem[] = [];
  resumoPorMes: MesResumo[] = [];
  resumoEspecialidades: EspecialidadeResumo[] = [];
  especialidadeHover: string | null = null;

  // Controle da tabela detalhada
  abaAtiva: 'empenhos' | 'ocs' = 'empenhos';
  termoBusca = '';

  // Estado da tela
  carregando = false;
  sincronizando = false;
  logoIndisponivel = false;
  ultimaAtualizacao: Date | null = null;
  mensagemStatus = '';
  erroStatus = '';

  ngOnInit(): void {
    this.carregarDadosDashboard();
  }

  get empenhosFiltrados(): Array<EmpenhoItem & { mesResolvido: string }> {
    const termo = this.termoBusca.trim().toLowerCase();
    return !termo
      ? this.empenhosExibicao
      : this.empenhosExibicao.filter(
          (e) =>
            (e.nomeOcs ?? '').toLowerCase().includes(termo) ||
            (e.numeroEmpenho ?? '').toLowerCase().includes(termo) ||
            (e.mesResolvido ?? '').toLowerCase().includes(termo) ||
            (e.nupProcesso ?? '').toLowerCase().includes(termo) ||
            (e.ordemBancaria ?? '').toLowerCase().includes(termo)
        );
  }

  get ocsFiltradas(): OcsItem[] {
    const termo = this.termoBusca.trim().toLowerCase();
    return !termo
      ? this.ocsLista
      : this.ocsLista.filter(
          (o) =>
            (o.nome ?? '').toLowerCase().includes(termo) ||
            (o.numeroOcs ?? '').toLowerCase().includes(termo) ||
            (o.especialidade ?? '').toLowerCase().includes(termo) ||
            (o.cnpj ?? '').toLowerCase().includes(termo)
        );
  }

  carregarDadosDashboard(): void {
    this.carregando = true;
    this.erroStatus = '';

    forkJoin({
      empenhos: this.http
        .get<EmpenhoItem[]>(`${this.apiUrl}/empenhos`)
        .pipe(catchError(() => of([] as EmpenhoItem[]))),
      ocs: this.http
        .get<OcsItem[]>(`${this.apiUrl}/ocs`)
        .pipe(catchError(() => of([] as OcsItem[]))),
      resumo: this.http
        .get<Record<string, unknown> | null>(`${this.apiUrl}/dashboard/resumo`)
        .pipe(catchError(() => of(null)))
    }).subscribe({
      next: ({ empenhos, ocs, resumo }) => {
        this.empenhos = Array.isArray(empenhos) ? empenhos : [];
        this.ocsLista = this.normalizarEDeduplicarOcs(Array.isArray(ocs) ? ocs : []);

        this.processarEmpenhosEMeses();

        this.contratosCount = this.ocsLista.length;
        this.ocsAtivasCount = this.ocsLista.filter((item) => item.ativa !== false).length;
        this.ocsComEmailCount = this.ocsLista.filter(
          (item) => !!item.email && item.email.trim() !== '' && item.email.trim() !== '-'
        ).length;

        if (resumo) {
          const valorResumo = Number(resumo['totalEmpenhos'] ?? resumo['valorTotalEmpenhos']);
          if (!Number.isNaN(valorResumo) && valorResumo > 0) {
            this.totalEmpenhosValor = valorResumo;
          }

          const liquidadoResumo = Number(resumo['totalLiquidado'] ?? resumo['liquidado']);
          if (!Number.isNaN(liquidadoResumo) && liquidadoResumo > 0) {
            this.totalLiquidadoValor = liquidadoResumo;
          }
        }

        this.totalALiquidarValor = Math.max(0, this.totalEmpenhosValor - this.totalLiquidadoValor);
        this.percentualLiquidado =
          this.totalEmpenhosValor > 0
            ? Math.min(100, Math.round((this.totalLiquidadoValor / this.totalEmpenhosValor) * 100))
            : 0;

        this.calcularEspecialidades();
        this.ultimaAtualizacao = new Date();
        this.carregando = false;
      },
      error: () => {
        this.carregando = false;
        this.erroStatus = 'Não foi possível conectar ao servidor Spring Boot (localhost:8080).';
      }
    });
  }

  sincronizarPlanilhaGoogle(): void {
    this.sincronizando = true;
    this.mensagemStatus = '';
    this.erroStatus = '';

    this.http
      .post<Record<string, unknown>>(`${this.apiUrl}/planilha/sincronizar-google`, null)
      .subscribe({
        next: (res) => {
          const ocsProc = res['ocsProcessadas'] ?? 0;
          const empProc = res['empenhosProcessados'] ?? 0;
          this.mensagemStatus = `Sincronização concluída: ${ocsProc} OCS e ${empProc} empenhos atualizados.`;
          this.sincronizando = false;
          this.carregarDadosDashboard();
        },
        error: () => {
          this.sincronizando = false;
          this.erroStatus =
            'Falha ao sincronizar com o Google Sheets. Verifique a permissão de leitura da planilha.';
        }
      });
  }

  private normalizarEDeduplicarOcs(listaBruta: OcsItem[]): OcsItem[] {
    const mapa = new Map<string, OcsItem>();

    for (const item of listaBruta) {
      const nome = (item.nome ?? '').trim();
      const num = (item.numeroOcs ?? '').trim();

      if ((!nome || nome === '-' || nome === '—') && (!num || num === '-' || num === '—')) {
        continue;
      }

      if (/^\d{1,2}\/\d{4}$/.test(nome) && !num) {
        continue;
      }

      const espLimpa = this.limparEspecialidade(item.especialidade);
      const registroLimpo: OcsItem = {
        ...item,
        nome: nome || `OCS ${num}`,
        numeroOcs: num || null,
        especialidade: espLimpa
      };

      const chave = (num || nome).toUpperCase();
      const existente = mapa.get(chave);

      if (!existente) {
        mapa.set(chave, registroLimpo);
      } else {
        const existenteTemEsp = Boolean(existente.especialidade);
        const novoTemEsp = Boolean(registroLimpo.especialidade);
        if ((!existenteTemEsp && novoTemEsp) || ((registroLimpo.id ?? 0) > (existente.id ?? 0) && novoTemEsp)) {
          mapa.set(chave, registroLimpo);
        }
      }
    }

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

  private isRotuloMes(texto?: string | null): boolean {
    if (!texto) return false;
    const t = texto.trim().toUpperCase();
    return (
      /^(JANEIRO|FEVEREIRO|MARÇO|MARCO|ABRIL|MAIO|JUNHO|JULHO|AGOSTO|SETEMBRO|OUTUBRO|NOVEMBRO|DEZEMBRO)(\s*(DE|\/|-)?\s*\d{2,4})?$/.test(
        t
      ) || /^\d{1,2}\/\d{4}$/.test(t)
    );
  }

  private isLinhaSeparadorOuVazia(item: EmpenhoItem): boolean {
    const nome = (item.nomeOcs ?? '').trim().toUpperCase();
    const nrEmp = (item.numeroEmpenho ?? '').trim().toUpperCase();
    const valor = this.extrairValorNumerico(item);

    if (!nome || nome === 'NAO INFORMADO' || nome === 'NOME' || nome === '-' || nome === '—') {
      return true;
    }
    if (this.isRotuloMes(nome) && valor === 0 && (!nrEmp || nrEmp === 'PENDENTE')) {
      return true;
    }
    if (nrEmp === 'NR EMPENHO' || nrEmp === 'EMPENHO') {
      return true;
    }
    return false;
  }

  private processarEmpenhosEMeses(): void {
    const mapaMeses = new Map<string, { total: number; quantidade: number }>();
    const validos: Array<EmpenhoItem & { mesResolvido: string }> = [];

    let mesCorrente: string | null = null;

    for (const emp of this.empenhos) {
      const campoMes = (
        emp.mesReferencia ??
        emp.mes_referencia ??
        emp.mes ??
        emp.competencia ??
        ''
      )
        .toString()
        .trim()
        .toUpperCase();

      if (campoMes && campoMes !== 'SEM MES' && campoMes !== 'SEM MÊS') {
        mesCorrente = campoMes;
      } else if (this.isRotuloMes(emp.nomeOcs)) {
        mesCorrente = (emp.nomeOcs ?? '').trim().toUpperCase();
      }

      if (this.isLinhaSeparadorOuVazia(emp)) {
        continue;
      }

      const mesFinal = mesCorrente ?? 'SEM MÊS';
      const valorItem = this.extrairValorNumerico(emp);

      validos.push({ ...emp, mesResolvido: mesFinal });

      const atual = mapaMeses.get(mesFinal) ?? { total: 0, quantidade: 0 };
      atual.total += valorItem;
      atual.quantidade += 1;
      mapaMeses.set(mesFinal, atual);
    }

    this.empenhosExibicao = validos;
    this.quantidadeEmpenhos = validos.length;

    this.totalEmpenhosValor = validos.reduce((acc, item) => acc + this.extrairValorNumerico(item), 0);
    const liquidados = validos.filter((item) => this.isLiquidado(item));
    this.empenhosComObCount = liquidados.length;
    this.totalLiquidadoValor = liquidados.reduce(
      (acc, item) => acc + this.extrairValorNumerico(item),
      0
    );

    const listaMeses = Array.from(mapaMeses.entries()).map(([mes, info]) => ({
      mes,
      total: info.total,
      quantidade: info.quantidade,
      percentual: 0
    }));

    const maiorValorMes = listaMeses.reduce((max, m) => Math.max(max, m.total), 0);
    this.resumoPorMes = listaMeses.map((m) => ({
      ...m,
      percentual: maiorValorMes > 0 ? Math.max(8, Math.round((m.total / maiorValorMes) * 100)) : 0
    }));
  }

  private calcularEspecialidades(): void {
    const mapaEsp = new Map<string, string[]>();

    for (const ocs of this.ocsLista) {
      const esp = this.limparEspecialidade(ocs.especialidade);
      if (!esp) continue;

      const nomeOcs = (ocs.nome ?? ocs.numeroOcs ?? 'OCS sem nome').trim();
      const listaAtual = mapaEsp.get(esp) ?? [];
      if (!listaAtual.includes(nomeOcs)) {
        listaAtual.push(nomeOcs);
      }
      mapaEsp.set(esp, listaAtual);
    }

    const totalOcs = this.ocsLista.length || 1;
    this.resumoEspecialidades = Array.from(mapaEsp.entries())
      .map(([nome, ocsNomes]) => ({
        nome,
        quantidade: ocsNomes.length,
        percentual: Math.round((ocsNomes.length / totalOcs) * 100),
        ocsNomes: ocsNomes.sort((a, b) => a.localeCompare(b, 'pt-BR'))
      }))
      .sort((a, b) => b.quantidade - a.quantidade);
  }

  extrairValorNumerico(item: EmpenhoItem): number {
    const bruto = item.valor ?? item.valorTotal ?? item.valorUnitario ?? 0;
    if (typeof bruto === 'number') {
      return Number.isFinite(bruto) ? bruto : 0;
    }
    const limpo = String(bruto)
      .replace('R$', '')
      .replace(/\s+/g, '')
      .replace(/\./g, '')
      .replace(',', '.');
    const numero = Number(limpo);
    return Number.isFinite(numero) ? numero : 0;
  }

  isLiquidado(item: EmpenhoItem): boolean {
    if (item.possuiOrdemBancaria === true) return true;
    const ob = String(item.ordemBancaria ?? '').trim().toUpperCase();
    return ob.length > 0 && ob !== 'NAO' && ob !== 'NÃO' && ob !== '-';
  }

  formatarCnpj(cnpj?: string | null): string {
    if (!cnpj) return '—';
    const d = cnpj.replace(/\D/g, '');
    if (d.length !== 14) return cnpj;
    return `${d.slice(0, 2)}.${d.slice(2, 5)}.${d.slice(5, 8)}/${d.slice(8, 12)}-${d.slice(12)}`;
  }
}