/**
 * Ajudas para a página no browser: sessão, menu lateral e pedidos feitos à API.
 */
import { expect, Locator, Page, Response } from '@playwright/test';
import { API } from './api';
import { Conta } from './contas';

/** AUX-13: chave da sessão no `sessionStorage` (`campus-carpool:sessao:<apiBaseUrl>`). */
const CHAVE_SESSAO = `campus-carpool:sessao:${API}`;

/** Preenche o formulário de `/entrar` (já aberto) com o email e a palavra-passe e prime «Entrar». */
export async function preencherEntrada(page: Page, email: string, palavraPasse: string) {
  await page.locator('#email').fill(email);
  await page.locator('#password').fill(palavraPasse);
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();
}

/**
 * Inicia sessão pelo formulário de `/entrar` e espera pela página inicial com sessão. Usado como
 * precondição «com sessão de X» (os cenários do próprio início de sessão verificam mais do que isto).
 */
export async function iniciarSessao(page: Page, conta: Conta): Promise<void> {
  await page.goto('/entrar');
  await preencherEntrada(page, conta.email, conta.palavraPasse);
  await expect(page).toHaveURL(/\/inicio$/);
}

/** AUX-13: lê o token da sessão aberta no separador (falha se não houver sessão). */
export async function tokenDaSessao(page: Page): Promise<string> {
  const guardada = await page.evaluate((chave) => sessionStorage.getItem(chave), CHAVE_SESSAO);
  if (!guardada) throw new Error('Não há sessão guardada no separador.');
  return (JSON.parse(guardada) as { accessToken: string }).accessToken;
}

/**
 * Expressão que aceita exatamente `texto`, com espaços nas pontas (especificação §3) e, no fim, o
 * botão «×» de fechar que o aviso global da aplicação junta à mensagem.
 */
function textoExato(texto: string): RegExp {
  const escapado = texto.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  return new RegExp(`^\\s*${escapado}\\s*(×\\s*)?$`);
}

/**
 * Verifica que a página mostra um alerta (`role="alert"`, erro do servidor ou da página) com
 * exatamente este texto.
 */
export async function esperarAlerta(page: Page, texto: string): Promise<void> {
  const alerta = page.getByRole('alert').filter({ hasText: texto });
  await expect(alerta).toBeVisible();
  await expect(alerta).toHaveText(textoExato(texto));
}

/** Verifica que a página mostra uma confirmação (`role="status"`) com exatamente este texto. */
export async function esperarConfirmacao(page: Page, texto: string): Promise<void> {
  const confirmacao = page.getByRole('status').filter({ hasText: texto });
  await expect(confirmacao).toBeVisible();
  await expect(confirmacao).toHaveText(textoExato(texto));
}

/** O menu lateral, que só existe com sessão. */
export function menuLateral(page: Page): Locator {
  return page.getByRole('navigation', { name: 'Navegação principal' });
}

/**
 * Começa a registar os pedidos que a página faz à API. Devolve a lista, que vai sendo preenchida
 * com «MÉTODO endereço»; serve para provar que um formulário inválido não chegou a enviar nada.
 */
export function observarPedidosApi(page: Page): string[] {
  const pedidos: string[] = [];
  page.on('request', (pedido) => {
    if (pedido.url().startsWith(API)) pedidos.push(`${pedido.method()} ${pedido.url()}`);
  });
  return pedidos;
}

/**
 * Começa a esperar pela resposta da API a um pedido `metodo` cujo caminho satisfaz `caminho`.
 * Chamar antes da ação que faz o pedido e esperar pela promessa depois dela.
 */
export function esperarRespostaApi(page: Page, metodo: string, caminho: RegExp): Promise<Response> {
  return page.waitForResponse(
    (resposta) =>
      resposta.request().method() === metodo &&
      resposta.url().startsWith(API) &&
      caminho.test(new URL(resposta.url()).pathname),
  );
}

/** Texto do campo `erro` de uma resposta de erro da API (contrato `{ erro }`). */
export async function erroDaResposta(resposta: Response): Promise<string> {
  const corpo = (await resposta.json()) as { erro?: string };
  if (!corpo.erro) throw new Error(`A resposta ${resposta.status()} não tem «erro».`);
  return corpo.erro;
}

/**
 * Espera pela resposta de erro da API, confirma o código HTTP (`codigo`, por exemplo 409 num conflito ou
 * 503 com os mapas em baixo) e verifica que o ecrã mostra um alerta com o texto do `erro` da resposta.
 * Chamar com a promessa de `esperarRespostaApi`, criada antes da ação que faz o pedido.
 */
export async function esperarAlertaDaApi(
  page: Page,
  resposta: Promise<Response>,
  codigo: number,
): Promise<void> {
  const recebida = await resposta;
  expect(recebida.status(), `código HTTP de ${recebida.url()}`).toBe(codigo);
  await esperarAlerta(page, await erroDaResposta(recebida));
}

/**
 * Espera que a página acabe de carregar: um título (`h1` ou `h2` no conteúdo) ou um alerta com texto
 * à vista, e nenhum «A carregar…». Só depois faz sentido verificar que uma ação não existe.
 */
export async function esperarPaginaPronta(page: Page): Promise<void> {
  const titulo = page.locator('main').locator('h1, h2');
  const alerta = page.getByRole('alert').filter({ hasText: /\S/ });
  await expect(titulo.or(alerta).first()).toBeVisible();
  await expect(page.getByText(/A carregar/)).toHaveCount(0);
}

/**
 * Entrada de uma viagem numa lista de viagens ou de pedidos (`li.item-viagem` de `/viagens`,
 * `/participacoes` e do histórico), pela origem, que é única por causa do sufixo.
 */
export function pedidoNaLista(page: Page, viagem: { origem: string }): Locator {
  return page.locator('li.item-viagem').filter({ hasText: viagem.origem });
}

/** Verifica que a página não mostra nenhum alerta com texto. */
export async function esperarSemAlertas(page: Page): Promise<void> {
  for (const alerta of await page.getByRole('alert').all()) await expect(alerta).toHaveText('');
}

/** Aceita a próxima caixa de confirmação do browser (`confirm`). */
export function aceitarConfirmacao(page: Page): void {
  page.once('dialog', (caixa) => void caixa.accept());
}

/** Recusa a próxima caixa de confirmação do browser (`confirm`), como premir «Cancelar». */
export function recusarConfirmacao(page: Page): void {
  page.once('dialog', (caixa) => void caixa.dismiss());
}

/**
 * Valor de um campo de uma lista de dados (`<dt>` com o nome, `<dd>` com o valor), como o perfil
 * ou o estado da viagem na gestão.
 */
export function campoDaLista(page: Page, nome: string): Locator {
  return page
    .locator('dl > div')
    .filter({ has: page.locator('dt', { hasText: textoExato(nome) }) })
    .locator('dd');
}

/**
 * Abre `endereco` e espera que a ligação ao hub de tempo real (`/hubs/pedidos`) fique pronta: o
 * servidor respondeu ao aperto de mão do SignalR (primeira mensagem recebida no WebSocket). Só a
 * partir daí a página recebe os avisos do tempo real (cenários de 5 segundos, P-05).
 */
export async function abrirComTempoReal(page: Page, endereco: string): Promise<void> {
  const pronta = new Promise<void>((resolver) => {
    page.on('websocket', (ligacao) => {
      if (ligacao.url().includes('/hubs/pedidos')) ligacao.once('framereceived', () => resolver());
    });
  });
  await page.goto(endereco);
  await pronta;
}
