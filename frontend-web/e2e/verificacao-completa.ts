/**
 * Repórter do Playwright que decide se a execução serve para o gate da pipeline (I095; achados T4a-01 e
 * T4a-02 da revisão). Corre depois de `relatorio-csv.ts` (ordem do `reporter` na configuração), por isso
 * já encontra o registo dos cenários escrito.
 *
 * A execução só é «APROVADA» se:
 * 1. acabou com o estado `passed` (nada falhou, nada foi interrompido);
 * 2. correu cada teste do inventário (`inventario-testes.txt`) exatamente uma vez, à espera de passar e a
 *    passar: um `test.skip`, um `test.fixme`, um `test.fail`, um filtro ou um caso ou variante em falta
 *    reprovam;
 * 3. não correu nenhum teste fora do inventário (o inventário tem de estar atualizado);
 * 4. escreveu, nesta execução, o registo completo `registo-cenarios-automatico.csv`, com todos os
 *    cenários do modelo I097 em «Passou» (sem o modelo, reprova).
 *
 * Escreve sempre `e2e/resultados/verificacao-completa.txt`: a primeira linha é `APROVADA` ou `REPROVADA`,
 * as seguintes dizem porquê (só títulos de testes e IDs, nunca dados das contas). Com
 * `E2E_EXIGIR_COMPLETA=1` (na pipeline), uma execução reprovada termina com erro; numa máquina local, com
 * filtros, só fica escrito o motivo.
 */
import { existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import type { FullConfig, FullResult, Reporter, Suite } from '@playwright/test/reporter';
import { chaveDoTeste, lerInventario } from './inventario';
import { lerCsv } from './relatorio-csv';

/** Coluna «Estado» do registo I097 (a nona, a contar de 0). */
const COLUNA_ESTADO = 8;

export default class VerificacaoCompleta implements Reporter {
  private pastaE2e = '';
  private raiz: Suite | undefined;
  /** Momento do início, para recusar um registo CSV antigo, de outra execução. */
  private inicio = 0;

  /** Guarda a pasta `e2e/` e a árvore dos testes desta execução, para a consultar no fim. */
  onBegin(config: FullConfig, suite: Suite): void {
    this.pastaE2e = dirname(config.configFile ?? '.');
    this.raiz = suite;
    this.inicio = Date.now();
  }

  /**
   * Junta os problemas, escreve o veredicto e, se for exigido, reprova a execução. É `async` porque o
   * Playwright só aceita a mudança de estado (`{ status }`) devolvida numa promessa.
   */
  async onEnd(resultado: FullResult): Promise<{ status?: FullResult['status'] } | undefined> {
    const problemas = [
      ...problemasDoEstado(resultado),
      ...problemasDosTestes(this.pastaE2e, this.raiz),
      ...problemasDoRegisto(this.pastaE2e, this.inicio),
    ];
    const aprovada = problemas.length === 0;
    const destino = resolve(this.pastaE2e, 'resultados/verificacao-completa.txt');
    mkdirSync(dirname(destino), { recursive: true });
    writeFileSync(destino, [aprovada ? 'APROVADA' : 'REPROVADA', ...problemas].join('\n') + '\n');

    console.log(`\nVerificação da execução completa: ${aprovada ? 'APROVADA' : 'REPROVADA'}`);
    for (const problema of problemas.slice(0, 20)) console.log(`  - ${problema}`);
    if (problemas.length > 20) console.log(`  … e mais ${problemas.length - 20} (ver ${destino})`);

    if (!aprovada && process.env['E2E_EXIGIR_COMPLETA'] === '1') return { status: 'failed' };
    return undefined;
  }
}

/** Regra 1: o estado final da execução tem de ser `passed`. */
function problemasDoEstado(resultado: FullResult): string[] {
  if (resultado.status === 'passed') return [];
  return [`A execução acabou com o estado «${resultado.status}».`];
}

/**
 * Regras 2 e 3: compara os testes desta execução com o inventário. Devolve um problema por teste em
 * falta, repetido, fora do inventário, ou que não estava à espera de passar ou não passou.
 */
function problemasDosTestes(pastaE2e: string, raiz: Suite | undefined): string[] {
  const inventario = new Set(lerInventario(pastaE2e));
  const testes = raiz?.allTests() ?? [];
  const problemas: string[] = [];
  const vistos = new Set<string>();

  for (const teste of testes) {
    const chave = chaveDoTeste(teste);
    if (!inventario.has(chave)) problemas.push(`Teste fora do inventário: ${chave}`);
    if (vistos.has(chave)) problemas.push(`Teste repetido: ${chave}`);
    vistos.add(chave);
    // `expectedStatus` é «skipped» num test.skip ou test.fixme e «failed» num test.fail.
    if (teste.expectedStatus !== 'passed') {
      problemas.push(`Teste marcado como «${teste.expectedStatus}»: ${chave}`);
    } else if (teste.results.at(-1)?.status !== 'passed') {
      const estado = teste.results.at(-1)?.status ?? 'sem resultado';
      problemas.push(`Teste com o resultado «${estado}»: ${chave}`);
    }
  }
  for (const chave of inventario) {
    if (!vistos.has(chave)) problemas.push(`Teste do inventário que não correu: ${chave}`);
  }
  return problemas;
}

/**
 * Regra 4: o registo completo existe, foi escrito por esta execução e tem todos os cenários do modelo
 * I097 em «Passou». Devolve um problema por cenário que não passou, ou um só se faltar um dos ficheiros.
 */
function problemasDoRegisto(pastaE2e: string, inicio: number): string[] {
  const modelo = resolve(
    pastaE2e,
    '../../docs/frontend-web/testes-de-sistema/I097-registo-cenarios-v01.csv',
  );
  const registo = resolve(pastaE2e, 'resultados/registo-cenarios-automatico.csv');
  if (!existsSync(modelo)) return [`Falta o modelo do registo I097: ${modelo}`];
  if (!existsSync(registo) || statSync(registo).mtimeMs < inicio) {
    return ['Esta execução não escreveu o registo completo (registo-cenarios-automatico.csv).'];
  }

  const estados = new Map<string, string>();
  for (const linha of lerCsv(readFileSync(registo, 'utf8')).slice(1)) {
    estados.set(linha[0], linha[COLUNA_ESTADO]);
  }
  const problemas: string[] = [];
  for (const linha of lerCsv(readFileSync(modelo, 'utf8')).slice(1)) {
    const estado = estados.get(linha[0]) || 'sem linha no registo';
    if (estado !== 'Passou') problemas.push(`Cenário ${linha[0]} no registo: ${estado}`);
  }
  return problemas;
}
