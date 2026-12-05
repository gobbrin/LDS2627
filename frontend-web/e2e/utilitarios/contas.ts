/**
 * Contas de teste (especificação §4.2). Cada teste cria as suas, com email único no domínio aceite
 * pela API de teste e uma palavra-passe válida gerada na execução. Não se usam dados pessoais reais.
 */
import { randomUUID } from 'node:crypto';
import { pedirApiComSucesso } from './api';
import { ultimoToken } from './canal-de-teste';

/** Papel da conta na especificação: NC, CD, PA, PB ou T3. */
export type Papel = 'NC' | 'CD' | 'PA' | 'PB' | 'T3';

/** Conta criada por um teste. `id` e `token` só existem nas contas confirmadas com sessão aberta. */
export interface Conta {
  nome: string;
  email: string;
  palavraPasse: string;
  /** Token da ligação de confirmação enviada no registo (AUX-02). */
  tokenConfirmacao: string;
  id?: string;
  token?: string;
}

/** Email único no domínio aceite: `<papel>-<uuid>@estg.ipp.pt`. */
export function emailUnico(papel: Papel): string {
  return `${papel.toLowerCase()}-${randomUUID()}@estg.ipp.pt`;
}

/** `P-VALIDA`: palavra-passe gerada, com mais de 8 caracteres, letras e dígitos. */
export function palavraPasseValida(): string {
  return `Teste-${randomUUID().slice(0, 8)}-a1`;
}

/**
 * Conta `NC`: registada pela API e por confirmar. Devolve os dados da conta e o token de
 * confirmação que o email falso recebeu.
 */
export async function criarContaPorConfirmar(
  papel: Papel,
  nome = 'Conta de Teste',
): Promise<Conta> {
  const email = emailUnico(papel);
  const palavraPasse = palavraPasseValida();
  await pedirApiComSucesso('POST', '/autenticacao/registo', 202, {
    nome,
    email,
    password: palavraPasse,
  });
  return { nome, email, palavraPasse, tokenConfirmacao: await ultimoToken(email) };
}

/**
 * AUX-01: conta confirmada (registo, token do email falso, confirmação). Inicia também uma sessão
 * pela API, para o teste poder preparar dados em nome desta conta; devolve o `id` e o `token`.
 */
export async function criarContaConfirmada(papel: Papel, nome?: string): Promise<Conta> {
  const conta = await criarContaPorConfirmar(papel, nome ?? `Utilizador ${papel}`);
  await pedirApiComSucesso('POST', '/autenticacao/confirmar', 204, {
    token: conta.tokenConfirmacao,
  });
  const sessao = (await pedirApiComSucesso('POST', '/autenticacao/login', 200, {
    email: conta.email,
    password: conta.palavraPasse,
  })) as { accessToken: string };
  const eu = (await pedirApiComSucesso(
    'GET',
    '/autenticacao/me',
    200,
    undefined,
    sessao.accessToken,
  )) as { id: string };
  return { ...conta, id: eu.id, token: sessao.accessToken };
}

/**
 * Conta confirmada com um nome único («PA 1a2b3c4d»), para o teste a encontrar pelo nome no ecrã
 * (conversas, notificações, avaliações) sem confundir com contas de outros testes.
 */
export function criarContaComNomeUnico(papel: Papel): Promise<Conta> {
  return criarContaConfirmada(papel, `${papel} ${randomUUID().slice(0, 8)}`);
}

/** Devolve o token de sessão da conta, ou falha se a conta não tiver sessão aberta pela API. */
export function tokenDe(conta: Conta): string {
  if (!conta.token) throw new Error(`A conta ${conta.email} não tem sessão aberta pela API.`);
  return conta.token;
}

/** Devolve o identificador da conta, ou falha se a conta não estiver confirmada. */
export function idDe(conta: Conta): string {
  if (!conta.id) throw new Error(`A conta ${conta.email} não tem identificador.`);
  return conta.id;
}
