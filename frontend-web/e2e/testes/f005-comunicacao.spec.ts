/**
 * Testes de sistema do frontend web, F005 — comunicação (especificação m4, §5.5, ST-WEB-F005-01 a
 * 09). Cada teste cria as suas contas, viagens e mensagens.
 *
 * Páginas: as mensagens individuais (`/mensagens`, a conversa abre com `?destinatario=<id>`) e os
 * avisos de uma viagem (`/avisos/:id`: o condutor publica, o condutor e os aceites leem).
 */
import { randomUUID } from 'node:crypto';
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { idDaConta } from '../utilitarios/canal-de-teste';
import {
  avisosDaViagem,
  enviarMensagem,
  publicarAviso,
  totalDeConversas,
} from '../utilitarios/comunicacao';
import { Conta, criarContaComNomeUnico, criarContaPorConfirmar, idDe } from '../utilitarios/contas';
import {
  esperarAlerta,
  esperarConfirmacao,
  iniciarSessao,
  observarPedidosApi,
} from '../utilitarios/pagina';
import {
  criarViagem,
  indisponibilizar,
  passageiroAceite,
  pedirParticipacao,
  sufixoUnico,
  Viagem,
} from '../utilitarios/viagens';

/** Abre a conversa com `outro` pelo endereço direto e espera pelo nome dele no título. */
async function abrirConversa(page: Page, outro: Conta): Promise<void> {
  await page.goto(`/mensagens?destinatario=${idDe(outro)}`);
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(outro.nome);
}

/** Textos das mensagens da conversa aberta, pela ordem do ecrã. */
const mensagensDaConversa = (page: Page) =>
  page.locator('[aria-live="polite"] article.card p.texto-livre');

/** Botões das conversas na lista (um por pessoa). */
const conversasDaLista = (page: Page) => page.locator('button.conversa');

/** Texto com exatamente `tamanho` caracteres, a começar por um sufixo único. */
function textoComTamanho(tamanho: number): string {
  const inicio = `Texto ${sufixoUnico()} `;
  return inicio + 'a'.repeat(tamanho - inicio.length);
}

/** Abre os avisos da viagem e espera que a lista acabe de carregar. */
async function abrirAvisos(page: Page, viagem: Viagem): Promise<void> {
  await page.goto(`/avisos/${viagem.id}`);
  await expect(page.getByRole('heading', { name: 'Avisos da viagem' })).toBeVisible();
  await expect(page.getByText('A carregar os avisos…')).toHaveCount(0);
}

/**
 * «Colar» texto num campo: insere-o como o utilizador o faria (não como `fill`, que muda o valor
 * diretamente e passaria o `maxlength`).
 */
async function colar(page: Page, campo: string, texto: string): Promise<void> {
  await page.locator(campo).focus();
  await page.keyboard.insertText(texto);
}

test('ST-WEB-F005-01 — Enviar mensagem individual', async ({ page, abrirOutraPagina }) => {
  const passageiro = await criarContaComNomeUnico('PA');
  const condutor = await criarContaComNomeUnico('CD');
  const texto = textoComTamanho(1000);
  await iniciarSessao(page, passageiro);

  // Passos 1 e 2: PA abre a conversa com CD, escreve e envia; a mensagem aparece completa.
  await abrirConversa(page, condutor);
  await page.locator('#texto-mensagem').fill(texto);
  await page.getByRole('button', { name: 'Enviar mensagem' }).click();
  await expect(mensagensDaConversa(page)).toHaveText([texto]);

  // Passo 3: CD abre a conversa com PA e vê a mensagem completa.
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, condutor);
  await abrirConversa(paginaCondutor, passageiro);
  await expect(mensagensDaConversa(paginaCondutor)).toHaveText([texto]);
});

/** Casos A e B de ST-WEB-F005-02: texto que fica vazio depois de cortar os espaços. */
const mensagensVazias = [
  { caso: 'caso A, vazio', texto: '' },
  { caso: 'caso B, só espaços', texto: '     ' },
];

for (const { caso, texto } of mensagensVazias) {
  test(`ST-WEB-F005-02 — Mensagem vazia ou demasiado longa (${caso})`, async ({ page }) => {
    const condutor = await criarContaComNomeUnico('CD');
    await iniciarSessao(page, await criarContaComNomeUnico('PA'));
    await abrirConversa(page, condutor);
    await expect(page.getByText('Ainda não há mensagens nesta conversa.')).toBeVisible();
    const pedidos = observarPedidosApi(page);

    await page.locator('#texto-mensagem').fill(texto);
    await page.getByRole('button', { name: 'Enviar mensagem' }).click();

    // O erro fica junto do campo (não é um alerta) e o campo recebe o foco, com a ajuda visível.
    await expect(page.locator('#erro-mensagem')).toHaveText('Escreve a mensagem.');
    await expect(page.locator('#texto-mensagem')).toBeFocused();
    await expect(page.locator('#ajuda-mensagem')).toBeVisible();
    await expect(page.locator('#ajuda-mensagem')).toContainText('De 1 a 1000 caracteres');
    await expect(page.getByRole('alert').filter({ hasText: 'Escreve a mensagem.' })).toHaveCount(0);
    // Nada é acrescentado à conversa nem enviado à API.
    await expect(page.getByText('Ainda não há mensagens nesta conversa.')).toBeVisible();
    expect(pedidos.filter((pedido) => pedido.startsWith('POST'))).toEqual([]);
  });
}

test('ST-WEB-F005-02 — Mensagem vazia ou demasiado longa (caso C, colar 1001 caracteres)', async ({
  page,
}) => {
  const condutor = await criarContaComNomeUnico('CD');
  await iniciarSessao(page, await criarContaComNomeUnico('PA'));
  await abrirConversa(page, condutor);

  await colar(page, '#texto-mensagem', textoComTamanho(1001));

  // O campo fica com 1000 caracteres e o contador diz «1000/1000».
  const valor = await page.locator('#texto-mensagem').inputValue();
  expect(valor).toHaveLength(1000);
  await expect(page.locator('#ajuda-mensagem')).toContainText('1000/1000');
});

/** Casos de ST-WEB-F005-03: destinatário que a API recusa. */
const destinatariosInvalidos = [
  {
    caso: 'caso A, conta por confirmar',
    destinatario: async () => idDaConta((await criarContaPorConfirmar('NC')).email),
  },
  { caso: 'caso B, UUID sem conta', destinatario: async () => randomUUID() },
];

for (const { caso, destinatario } of destinatariosInvalidos) {
  test(`ST-WEB-F005-03 — Destinatário inválido (${caso})`, async ({ page }) => {
    const passageiro = await criarContaComNomeUnico('PA');
    const id = await destinatario();
    await iniciarSessao(page, passageiro);

    // Passo 1: abrir a conversa pelo endereço direto; passo 2: enviar, se for oferecido.
    await page.goto(`/mensagens?destinatario=${id}`);
    const enviar = page.getByRole('button', { name: 'Enviar mensagem' });
    await expect(enviar).toBeVisible();
    await page.locator('#texto-mensagem').fill(`Olá ${sufixoUnico()}`);
    await enviar.click();

    await esperarAlerta(page, 'O destinatário não existe ou não tem a conta confirmada.');
    expect(await totalDeConversas(passageiro)).toBe(0);
  });
}

test('ST-WEB-F005-03 — Destinatário inválido (caso C, o próprio)', async ({ page }) => {
  const passageiro = await criarContaComNomeUnico('PA');
  await iniciarSessao(page, passageiro);

  // Ao abrir a conversa consigo próprio.
  await page.goto(`/mensagens?destinatario=${idDe(passageiro)}`);
  await esperarAlerta(page, 'Não podes consultar uma conversa contigo próprio.');

  // Ao enviar.
  await page.locator('#texto-mensagem').fill(`Olá ${sufixoUnico()}`);
  await page.getByRole('button', { name: 'Enviar mensagem' }).click();
  await esperarAlerta(page, 'Não podes enviar mensagens para ti próprio.');
  expect(await totalDeConversas(passageiro)).toBe(0);
});

test('ST-WEB-F005-04 — Lista de conversas', async ({ page, abrirOutraPagina }) => {
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  const cd = await criarContaComNomeUnico('CD');
  const t3 = await criarContaComNomeUnico('T3');
  await enviarMensagem(pa, cd, 'Olá, condutor.');
  await enviarMensagem(cd, pa, 'Olá, passageiro.');
  await enviarMensagem(pb, pa, 'Vamos juntos?');
  await enviarMensagem(pb, t3, 'Olá, T3.');
  await enviarMensagem(t3, pb, 'Olá, PB.');

  // Passo 1: PA vê exatamente as conversas com CD e com PB (a mais recente primeiro).
  await iniciarSessao(page, pa);
  await page.goto('/mensagens');
  await expect(conversasDaLista(page)).toHaveCount(2);
  await expect(conversasDaLista(page).nth(0)).toContainText(pb.nome);
  await expect(conversasDaLista(page).nth(1)).toContainText(cd.nome);

  // Passo 2: uma conta nova ainda não tem mensagens.
  const paginaNova = await abrirOutraPagina();
  await iniciarSessao(paginaNova, await criarContaComNomeUnico('T3'));
  await paginaNova.goto('/mensagens');
  await expect(paginaNova.getByText(/^Sem conversas\./)).toBeVisible();
  await expect(conversasDaLista(paginaNova)).toHaveCount(0);
});

test('ST-WEB-F005-04 — Lista de conversas (variante, a conversa fica no endereço)', async ({
  page,
}) => {
  const pa = await criarContaComNomeUnico('PA');
  const cd = await criarContaComNomeUnico('CD');
  await enviarMensagem(cd, pa, 'Mensagem para a variante.');
  await iniciarSessao(page, pa);
  await page.goto('/mensagens');

  await conversasDaLista(page).filter({ hasText: cd.nome }).click();
  await expect(page).toHaveURL(new RegExp(`[?&]destinatario=${idDe(cd)}`));
  await expect(mensagensDaConversa(page)).toHaveText(['Mensagem para a variante.']);

  // Recarregar não fecha a conversa.
  await page.reload();
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(cd.nome);
  await expect(mensagensDaConversa(page)).toHaveText(['Mensagem para a variante.']);
});

test('ST-WEB-F005-05 — Ordem das mensagens', async ({ page }) => {
  const pa = await criarContaComNomeUnico('PA');
  const cd = await criarContaComNomeUnico('CD');
  // M1, M2 e M3, por esta ordem de envio, alternando quem envia.
  await enviarMensagem(pa, cd, 'M1 primeira');
  await enviarMensagem(cd, pa, 'M2 segunda');
  await enviarMensagem(pa, cd, 'M3 terceira');
  await iniciarSessao(page, pa);

  await abrirConversa(page, cd);

  await expect(mensagensDaConversa(page)).toHaveText(['M1 primeira', 'M2 segunda', 'M3 terceira']);
});

test('ST-WEB-F005-06 — Enviar aviso aos passageiros', async ({ page, abrirOutraPagina }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  await passageiroAceite(cd, pb, viagem, { recolha: `Lixa ${viagem.sufixo}`, destino: null });
  const aviso = textoComTamanho(100);

  // Passo 1: o condutor publica o aviso.
  await iniciarSessao(page, cd);
  await abrirAvisos(page, viagem);
  await page.locator('#texto-aviso').fill(aviso);
  await page.getByRole('button', { name: 'Publicar aviso' }).click();
  await esperarConfirmacao(page, 'Aviso enviado aos passageiros aceites.');

  // Passos 2 e 3: PA e PB leem o aviso completo.
  for (const passageiro of [pa, pb]) {
    const pagina = await abrirOutraPagina();
    await iniciarSessao(pagina, passageiro);
    await abrirAvisos(pagina, viagem);
    await expect(pagina.locator('article.card p.texto-livre')).toHaveText([aviso]);
  }
});

test('ST-WEB-F005-07 — Aviso inválido (caso A, vazio)', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  await iniciarSessao(page, cd);
  await abrirAvisos(page, viagem);

  await page.getByRole('button', { name: 'Publicar aviso' }).click();

  await expect(page.locator('#erro-aviso')).toHaveText('Escreve o aviso.');
  await expect(page.locator('#texto-aviso')).toBeFocused();
  // PA não recebe nenhum aviso.
  expect(await avisosDaViagem(pa, viagem)).toEqual([]);
});

test('ST-WEB-F005-07 — Aviso inválido (caso B, colar 101 caracteres)', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, await criarContaComNomeUnico('PA'), viagem);
  await iniciarSessao(page, cd);
  await abrirAvisos(page, viagem);

  await colar(page, '#texto-aviso', textoComTamanho(101));

  const valor = await page.locator('#texto-aviso').inputValue();
  expect(valor).toHaveLength(100);
  await expect(page.locator('#ajuda-aviso')).toContainText('100/100');
});

test('ST-WEB-F005-08 — Aviso em viagem não Ativa', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, await criarContaComNomeUnico('PA'), viagem);
  await iniciarSessao(page, cd);
  await abrirAvisos(page, viagem);
  await expect(page.locator('#texto-aviso')).toBeVisible();

  // A viagem é indisponibilizada pela API depois de a página abrir.
  await indisponibilizar(cd, viagem);
  await page.locator('#texto-aviso').fill(`Aviso ${sufixoUnico()}`);
  await page.getByRole('button', { name: 'Publicar aviso' }).click();

  await esperarAlerta(page, 'A viagem não está ativa.');
  expect(await avisosDaViagem(cd, viagem)).toEqual([]);
});

test('ST-WEB-F005-08 — Aviso em viagem não Ativa (variante, abrir de novo os avisos)', async ({
  page,
}) => {
  const cd = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, await criarContaComNomeUnico('PA'), viagem);
  await indisponibilizar(cd, viagem);
  await iniciarSessao(page, cd);

  await abrirAvisos(page, viagem);

  await expect(page.getByText('Só se publicam avisos em viagens ativas.')).toBeVisible();
  await expect(page.locator('#texto-aviso')).toHaveCount(0);
});

test('ST-WEB-F005-09 — Avisos ocultos a quem não participa', async ({ page, abrirOutraPagina }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pb = await criarContaComNomeUnico('PB');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, await criarContaComNomeUnico('PA'), viagem);
  await pedirParticipacao(pb, viagem);
  const aviso = `Aviso reservado ${sufixoUnico()}`;
  await publicarAviso(cd, viagem, aviso);

  // Passo 1: PB, com o pedido pendente.
  await verificarAvisoOculto(page, pb, viagem, aviso);
  // Passo 2: T3, sem relação com a viagem.
  const paginaTerceiro = await abrirOutraPagina();
  await verificarAvisoOculto(paginaTerceiro, await criarContaComNomeUnico('T3'), viagem, aviso);
});

/**
 * Com a sessão de `conta`, abre os detalhes e os avisos da viagem e verifica que o texto do aviso
 * não aparece em nenhum dos dois (a API recusa os avisos a quem não participa: fica um alerta).
 */
async function verificarAvisoOculto(pagina: Page, conta: Conta, viagem: Viagem, aviso: string) {
  await iniciarSessao(pagina, conta);
  await pagina.goto(`/pesquisa/${viagem.id}`);
  await expect(pagina.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(pagina.getByText(aviso)).toHaveCount(0);

  await pagina.goto(`/avisos/${viagem.id}`);
  await expect(pagina.getByRole('alert').filter({ hasText: /\S/ })).toBeVisible();
  await expect(pagina.getByText(aviso)).toHaveCount(0);
}
