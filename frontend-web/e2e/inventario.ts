/**
 * Inventário versionado dos testes de sistema web (`e2e/inventario-testes.txt`, achado T4a-02 da revisão
 * da I095): a lista de todos os testes que uma execução completa tem de correr, um por linha, no formato
 * «ficheiro › título» (com os `describe` pelo meio, se houver). Usado pelos dois repórteres: o do registo
 * (`relatorio-csv.ts`), para saber quantos testes tem cada cenário, e o da verificação
 * (`verificacao-completa.ts`), para aprovar ou reprovar a execução.
 */
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import type { TestCase } from '@playwright/test/reporter';

/** Identificador do cenário no título do teste (`ST-WEB-F001-03 …`). */
export const IDENTIFICADOR = /ST-WEB-[A-Z0-9]+-\d+/;

/**
 * Lê o inventário da pasta `e2e/` indicada. Devolve as chaves dos testes, sem as linhas de comentário
 * (`#`) nem as vazias. Lança um erro se o ficheiro não existir.
 */
export function lerInventario(pastaE2e: string): string[] {
  const texto = readFileSync(resolve(pastaE2e, 'inventario-testes.txt'), 'utf8');
  return texto
    .split('\n')
    .map((linha) => linha.trim())
    .filter((linha) => linha !== '' && !linha.startsWith('#'));
}

/**
 * Chave de um teste no inventário: o caminho do título sem a raiz nem o projeto (`chrome`), isto é,
 * «ficheiro › título». Exemplo: `f001-perfil.spec.ts › ST-WEB-F001-21 — Consultar o próprio perfil`.
 */
export function chaveDoTeste(teste: TestCase): string {
  return teste.titlePath().slice(2).join(' › ');
}

/** Número de testes de cada cenário no inventário (um cenário com três casos tem 3). */
export function testesPorCenario(chaves: string[]): Map<string, number> {
  const contagem = new Map<string, number>();
  for (const chave of chaves) {
    const id = IDENTIFICADOR.exec(chave)?.[0];
    if (id) contagem.set(id, (contagem.get(id) ?? 0) + 1);
  }
  return contagem;
}
