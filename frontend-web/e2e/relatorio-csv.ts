/**
 * Repórter do Playwright que escreve o registo dos cenários (I097) a partir de uma execução automática.
 *
 * Parte do modelo `docs/frontend-web/testes-de-sistema/I097-registo-cenarios-v01.csv` (as mesmas colunas e
 * linhas, separadas por `;`) e preenche, para cada cenário executado, «Resultado observado», «Estado»,
 * «Data e hora», «Executor da sessão», «Versão / commit», «Evidência» e «Desvio / defeito». Os cenários
 * sem teste ficam «Por executar». O modelo nunca é alterado: o resultado vai para
 * `e2e/resultados/registo-cenarios-automatico.csv`, pasta ignorada pelo git.
 *
 * Cada teste tem o identificador do cenário no título (`ST-WEB-F001-03 …`). Um cenário com vários testes
 * (casos de dados ou browsers) fica com o pior resultado: Falhou, depois Saltado, depois Passou. Um cenário
 * só passa se todos os seus testes do inventário versionado (`inventario-testes.txt`) tiverem passado; os
 * que ficaram sem resultado (caso ou variante filtrado, ou execução interrompida) deixam-no «Saltado».
 *
 * Execução parcial: se a execução não incluir todos os testes do inventário (filtro `-g`, um só ficheiro)
 * ou for interrompida, o resultado vai para `registo-cenarios-parcial.csv`, para nunca se confundir com o
 * registo de uma execução completa. Quem decide se a execução serve para o gate é
 * `verificacao-completa.ts`, não este repórter.
 *
 * «Desvio / defeito» leva os desvios declarados face à especificação (`DESVIOS`), mesmo quando o cenário
 * passa, e «Por analisar» quando não passa.
 */
import { execSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, relative, resolve } from 'node:path';
import { stripVTControlCharacters } from 'node:util';
import type {
  FullConfig,
  FullResult,
  Reporter,
  Suite,
  TestCase,
  TestResult,
} from '@playwright/test/reporter';
import { chaveDoTeste, IDENTIFICADOR, lerInventario, testesPorCenario } from './inventario';

type Estado = 'Passou' | 'Falhou' | 'Saltado';

/** O que se sabe de um cenário depois da execução dos seus testes. */
interface ResultadoCenario {
  estado: Estado;
  testes: number;
  inicio: Date;
  observacoes: string[];
  evidencias: string[];
}

const SEPARADOR = ';';
// Gravidade de cada estado, para o pior resultado ganhar.
const GRAVIDADE: Record<Estado, number> = { Passou: 0, Saltado: 1, Falhou: 2 };

const SO_CHROME = 'Só Chrome: Firefox, Edge e Safari por executar (RNF-COM-01).';
const SEM_LIMITADOR = 'Limitador de pedidos desligado no anfitrião de teste (§4.4).';

/**
 * Desvios declarados face à especificação, por cenário (README do e2e). Não são falhas: dizem como o
 * cenário foi automatizado quando isso difere do que a especificação descreve.
 */
const DESVIOS: Record<string, string> = {
  'ST-WEB-F001-02': `${SO_CHROME} ${SEM_LIMITADOR}`,
  'ST-WEB-F001-03': SEM_LIMITADOR,
  'ST-WEB-F001-04': SEM_LIMITADOR,
  'ST-WEB-F001-05': SEM_LIMITADOR,
  'ST-WEB-F001-06': SEM_LIMITADOR,
  'ST-WEB-F001-07': SO_CHROME,
  'ST-WEB-F001-11': SEM_LIMITADOR,
  'ST-WEB-F001-12': SEM_LIMITADOR,
  'ST-WEB-F001-13': SEM_LIMITADOR,
  'ST-WEB-F001-14': `${SO_CHROME} ${SEM_LIMITADOR}`,
  'ST-WEB-F001-15': SEM_LIMITADOR,
  'ST-WEB-F001-16': SEM_LIMITADOR,
  'ST-WEB-F001-17': SEM_LIMITADOR,
  'ST-WEB-F002-01': SO_CHROME,
  'ST-WEB-F002-13':
    'Mapas falsos: a simulação dá a mesma distância da rota anterior; o teste confirma que o ecrã ' +
    'mostra os valores da API, sem distinguir as duas rotas pelo número.',
  'ST-WEB-F003-01': SO_CHROME,
  'ST-WEB-F003-04':
    'Caso B: a resposta de GET /pesquisa/viagens é trocada no browser por uma lista vazia ' +
    '(page.route), porque a base de dados de teste é partilhada.',
  'ST-WEB-F004-01': SO_CHROME,
  'ST-WEB-F004-11': SO_CHROME,
  'ST-WEB-F004-13': SO_CHROME,
  'ST-WEB-F005-01': SO_CHROME,
  'ST-WEB-F005-02': 'Caso C: «colar» com keyboard.insertText, que respeita o maxlength.',
  'ST-WEB-F005-03':
    'Caso A: o identificador de NC é lido pelo canal de teste (AUX-14, GET /contas/id), ' +
    'que não existe na API entregue.',
  'ST-WEB-F005-07': 'Caso B: «colar» com keyboard.insertText, que respeita o maxlength.',
  'ST-WEB-F006-01': SO_CHROME,
  'ST-WEB-F006-05': 'Hub bloqueado com page.routeWebSocket (fecha cada ligação), em vez de CDP.',
  'ST-WEB-F007-01': SO_CHROME,
  'ST-WEB-F008-01':
    'Linha da rota falsa, que passa pelos pontos; a HERE real só em verificação manual.',
  'ST-WEB-F008-06':
    'Linha da rota falsa, que passa pelos pontos; a HERE real só em verificação manual.',
  'ST-WEB-F009-01': SO_CHROME,
  'ST-WEB-TR-02':
    'Parcial: provoca erros em 13 das 20 rotas e só procura as cinco palavras inglesas da ' +
    'especificação.',
};

export default class RelatorioCsv implements Reporter {
  private pastaFrontend = '';
  private readonly cenarios = new Map<string, ResultadoCenario>();
  /** Número de testes de cada cenário no inventário versionado (não só os que esta execução corre). */
  private previstos = new Map<string, number>();
  /** Cenários com pelo menos um teste nesta execução (depois dos filtros). */
  private readonly cenariosNestaExecucao = new Set<string>();
  /** Verdadeiro se algum teste do inventário ficou de fora desta execução (filtro ou ficheiro). */
  private faltamTestes = false;

  /**
   * Guarda a pasta do frontend (a seguir à de `e2e/`), base de todos os caminhos, lê do inventário os
   * testes de cada cenário e compara-o com os testes desta execução, para saber se é parcial.
   */
  onBegin(config: FullConfig, suite: Suite): void {
    const pastaE2e = dirname(config.configFile ?? '.');
    this.pastaFrontend = resolve(pastaE2e, '..');
    const inventario = lerInventario(pastaE2e);
    this.previstos = testesPorCenario(inventario);
    const chavesNestaExecucao = new Set<string>();
    for (const teste of suite.allTests()) {
      chavesNestaExecucao.add(chaveDoTeste(teste));
      const id = IDENTIFICADOR.exec(teste.title)?.[0];
      if (id) this.cenariosNestaExecucao.add(id);
    }
    this.faltamTestes = inventario.some((chave) => !chavesNestaExecucao.has(chave));
  }

  /** Junta o resultado do teste ao do seu cenário. */
  onTestEnd(teste: TestCase, resultado: TestResult): void {
    const id = IDENTIFICADOR.exec(teste.title)?.[0];
    if (!id) return;
    const estado = estadoDoTeste(teste, resultado);
    const atual = this.cenarios.get(id) ?? {
      estado,
      testes: 0,
      inicio: resultado.startTime,
      observacoes: [],
      evidencias: [],
    };
    atual.testes += 1;
    if (GRAVIDADE[estado] > GRAVIDADE[atual.estado]) atual.estado = estado;
    if (resultado.startTime < atual.inicio) atual.inicio = resultado.startTime;
    if (estado !== 'Passou') atual.observacoes.push(`${teste.title}: ${motivo(resultado)}`);
    for (const anexo of resultado.attachments) {
      if (anexo.path) atual.evidencias.push(relative(this.pastaFrontend, anexo.path));
    }
    this.cenarios.set(id, atual);
  }

  /** Escreve o CSV (completo ou parcial) e um resumo na consola. */
  onEnd(resultadoFinal: FullResult): void {
    const modelo = resolve(
      this.pastaFrontend,
      '../docs/frontend-web/testes-de-sistema/I097-registo-cenarios-v01.csv',
    );
    const linhas = existsSync(modelo) ? lerCsv(readFileSync(modelo, 'utf8')) : [CABECALHO];
    this.marcarTestesSemResultado();
    // Parcial: faltam testes do inventário nesta execução, ou a execução foi interrompida.
    const parcial = this.faltamTestes || resultadoFinal.status === 'interrupted';
    const nomeDoFicheiro = parcial
      ? 'registo-cenarios-parcial.csv'
      : 'registo-cenarios-automatico.csv';
    const destino = resolve(this.pastaFrontend, 'e2e/resultados', nomeDoFicheiro);
    const versao = versaoDoCodigo(this.pastaFrontend);
    const usados = new Set<string>();

    for (const linha of linhas.slice(1)) {
      const cenario = this.cenarios.get(linha[0]);
      if (!cenario) continue;
      preencher(linha, cenario, versao);
      usados.add(linha[0]);
    }
    // Um teste cujo cenário não está no modelo também fica registado, no fim.
    for (const [id, cenario] of this.cenarios) {
      if (usados.has(id)) continue;
      const linha = [id, ...new Array<string>(CABECALHO.length - 1).fill('')];
      preencher(linha, cenario, versao);
      linhas.push(linha);
    }

    mkdirSync(dirname(destino), { recursive: true });
    writeFileSync(destino, '﻿' + linhas.map(escreverLinha).join('\n') + '\n', 'utf8');
    const tipo = parcial ? 'execução parcial' : 'execução completa';
    console.log(`\nRegisto dos cenários (${tipo}): ${resumo(this.cenarios)} → ${destino}`);
  }

  /**
   * Um cenário desta execução com testes do inventário que não chegaram a ter resultado (um caso ou uma
   * variante filtrado, ou a execução interrompida) não pode passar: fica «Saltado», com o motivo nas
   * observações. Os cenários sem nenhum teste nesta execução ficam «Por executar».
   */
  private marcarTestesSemResultado(): void {
    for (const [id, previstos] of this.previstos) {
      if (!this.cenariosNestaExecucao.has(id)) continue;
      const cenario = this.cenarios.get(id) ?? {
        estado: 'Passou' as Estado,
        testes: 0,
        inicio: new Date(),
        observacoes: [],
        evidencias: [],
      };
      const semResultado = previstos - cenario.testes;
      if (semResultado <= 0) continue;
      if (GRAVIDADE[cenario.estado] < GRAVIDADE.Saltado) cenario.estado = 'Saltado';
      cenario.observacoes.push(`${semResultado} de ${previstos} teste(s) sem resultado.`);
      this.cenarios.set(id, cenario);
    }
  }
}

/** Colunas do registo I097, usadas só se o modelo não existir. */
const CABECALHO = [
  'ID',
  'Cenário',
  'Rastreio',
  'Precondições',
  'Dados',
  'Passos',
  'Resultado esperado',
  'Resultado observado',
  'Estado',
  'Data e hora',
  'Executor da sessão',
  'Versão / commit',
  'Evidência',
  'Desvio / defeito',
];

/**
 * Converte o estado do Playwright no da especificação (§3, critério de passagem). Um teste passa quando
 * acaba como era esperado (`expectedStatus`; por exemplo, um `test.fail` que falha mesmo).
 */
function estadoDoTeste(teste: TestCase, resultado: TestResult): Estado {
  if (resultado.status === 'skipped') return 'Saltado';
  if (resultado.status === teste.expectedStatus) return 'Passou';
  return 'Falhou';
}

/** Primeira linha do erro, ou o motivo do salto, sem os códigos de cor da consola. */
function motivo(resultado: TestResult): string {
  if (resultado.status === 'skipped') {
    const salto = resultado.annotations.find((anotacao) => anotacao.type === 'skip');
    return `saltado (${salto?.description ?? 'sem motivo'})`;
  }
  const texto = resultado.error?.message ?? resultado.status;
  return stripVTControlCharacters(texto).split('\n')[0].trim();
}

/** Preenche as colunas 7 a 13 (da «Resultado observado» à «Desvio / defeito») de uma linha. */
function preencher(linha: string[], cenario: ResultadoCenario, versao: string): void {
  const passou = cenario.estado === 'Passou';
  linha[7] = passou
    ? `Todos os pontos do resultado esperado verificados (${cenario.testes} teste(s)).`
    : cenario.observacoes.join(' | ');
  linha[8] = cenario.estado;
  linha[9] = dataHoraDePortugal(cenario.inicio);
  linha[10] = 'Automático (Playwright)';
  linha[11] = versao;
  linha[12] = ['e2e/resultados/relatorio-html/index.html', ...cenario.evidencias].join(' ');
  // Desvio declarado (se houver) e, se o cenário não passou, «Por analisar».
  const desvio = DESVIOS[linha[0]] ?? '';
  linha[13] = passou ? desvio : [desvio, 'Por analisar'].filter((texto) => texto).join(' ');
}

/** Data e hora em Portugal, «AAAA-MM-DD HH:MM» (o formato sueco dá esta ordem). */
function dataHoraDePortugal(data: Date): string {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Europe/Lisbon',
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(data);
}

/**
 * SHA curto do commit testado; se o código do frontend ou do backend tiver alterações por commitar,
 * acrescenta a marca, porque nesse caso o commit não descreve tudo o que foi testado.
 */
function versaoDoCodigo(pastaFrontend: string): string {
  try {
    const git = (argumentos: string) =>
      execSync(`git ${argumentos}`, { cwd: pastaFrontend, encoding: 'utf8' }).trim();
    const sha = git('rev-parse --short HEAD');
    const alteracoes = git('status --porcelain -- . ../backend');
    return alteracoes ? `${sha} (com alterações por commitar)` : sha;
  } catch {
    return 'desconhecida (sem git)';
  }
}

/** «12 passaram, 1 falhou, 0 saltados». */
function resumo(cenarios: Map<string, ResultadoCenario>): string {
  const contar = (estado: Estado) =>
    [...cenarios.values()].filter((c) => c.estado === estado).length;
  return `${contar('Passou')} passaram, ${contar('Falhou')} falharam, ${contar('Saltado')} saltados`;
}

/**
 * Lê um CSV com `;`, campos entre aspas quando têm `;`, aspas ou mudanças de linha, e aspas
 * duplicadas dentro dos campos. Devolve as linhas como listas de campos (a primeira é o cabeçalho).
 */
export function lerCsv(texto: string): string[][] {
  const linhas: string[][] = [];
  let linha: string[] = [];
  let campo = '';
  let entreAspas = false;
  const conteudo = texto.replace(/^\uFEFF/, '').replace(/\r\n/g, '\n');

  for (let i = 0; i < conteudo.length; i++) {
    const c = conteudo[i];
    if (entreAspas) {
      if (c === '"' && conteudo[i + 1] === '"') {
        campo += '"';
        i++;
      } else if (c === '"') {
        entreAspas = false;
      } else {
        campo += c;
      }
    } else if (c === '"') {
      entreAspas = true;
    } else if (c === SEPARADOR) {
      linha.push(campo);
      campo = '';
    } else if (c === '\n') {
      linha.push(campo);
      linhas.push(linha);
      linha = [];
      campo = '';
    } else {
      campo += c;
    }
  }
  if (campo || linha.length) linhas.push([...linha, campo]);
  return linhas;
}

/** Escreve uma linha do CSV, com aspas só nos campos que as exigem. */
function escreverLinha(campos: string[]): string {
  return campos
    .map((campo) => (/[;"\n]/.test(campo) ? `"${campo.replace(/"/g, '""')}"` : campo))
    .join(SEPARADOR);
}
