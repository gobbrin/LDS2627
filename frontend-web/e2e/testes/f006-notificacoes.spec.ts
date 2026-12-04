/**
 * Testes de sistema do frontend web, F006 — notificações (especificação m4, §5.6, ST-WEB-F006-01 a
 * 07). Cada teste cria as suas contas e notificações.
 *
 * Página: `/notificacoes` (da mais recente para a mais antiga, 20 por página; cada uma liga ao que
 * lhe diz respeito). O tempo real chega pelo hub `/hubs/pedidos` (WebSocket); os cenários de 5
 * segundos esperam que a ligação esteja pronta antes de a outra conta agir (`abrirComTempoReal`).
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import {
  enviarMensagem,
  notificacoesDe,
  prepararSeisNotificacoes,
  publicarAviso,
} from '../utilitarios/comunicacao';
import { Conta, criarContaComNomeUnico, idDe } from '../utilitarios/contas';
import {
  abrirComTempoReal,
  aceitarConfirmacao,
  esperarSemAlertas,
  iniciarSessao,
  observarPedidosApi,
  pedidoNaLista,
} from '../utilitarios/pagina';
import {
  criarViagem,
  decidirPedido,
  passageiroAceite,
  pedirParticipacao,
  sufixoUnico,
} from '../utilitarios/viagens';

/** P-05: o novo estado tem de aparecer em 5 segundos ou menos. */
const CINCO_SEGUNDOS = 5_000;

/** Cartões das notificações da página, pela ordem do ecrã. */
const cartoes = (page: Page) => page.locator('article.card');

/** Abre as notificações e espera pela contagem das por ler (a lista já chegou). */
async function abrirNotificacoes(page: Page): Promise<void> {
  await page.goto('/notificacoes');
  await expect(page.getByText(/^\d+ por ler$/)).toBeVisible();
}

test('ST-WEB-F006-01 — Consultar notificações', async ({ page }) => {
  const pa = await criarContaComNomeUnico('PA');
  const { condutor } = await prepararSeisNotificacoes(pa);
  // T3 recebeu uma mensagem de CD: não pode aparecer a PA.
  const t3 = await criarContaComNomeUnico('T3');
  await enviarMensagem(condutor, t3, `Só para T3 ${sufixoUnico()}`);
  await iniciarSessao(page, pa);

  await abrirNotificacoes(page);

  // As 6 notificações, uma de cada tipo, da mais recente para a mais antiga.
  const titulos = [
    'Nova mensagem',
    'Aviso do condutor',
    'Alteração da viagem',
    'Pedido rejeitado',
    'Pedido aceite',
    'Pedido recebido',
  ];
  await expect(cartoes(page).locator('h2')).toHaveText(titulos.map((t) => `${t} · Nova`));
  await expect(page.getByText(`Só para T3`)).toHaveCount(0);
});

test('ST-WEB-F006-01 — Consultar notificações (variante, a página fica no endereço)', async ({
  page,
}) => {
  const pa = await criarContaComNomeUnico('PA');
  const cd = await criarContaComNomeUnico('CD');
  // 21 mensagens dão 21 notificações: duas páginas de 20.
  for (let numero = 1; numero <= 21; numero++) await enviarMensagem(cd, pa, `Mensagem ${numero}`);
  await iniciarSessao(page, pa);
  await abrirNotificacoes(page);
  await expect(cartoes(page)).toHaveCount(20);

  await page.getByRole('button', { name: 'Seguinte' }).click();
  await expect(page).toHaveURL(/[?&]pagina=2/);
  await expect(cartoes(page)).toHaveCount(1);

  await page.reload();
  await expect(page.getByText('Página 2 de 2')).toBeVisible();
  await expect(cartoes(page)).toHaveCount(1);
});

test('ST-WEB-F006-02 — Atualização do passageiro em 5 segundos', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const aceitar = await criarViagem(cd);
  const rejeitar = await criarViagem(cd);
  const pedidoAceitar = await pedirParticipacao(pa, aceitar);
  const pedidoRejeitar = await pedirParticipacao(pa, rejeitar);
  await iniciarSessao(page, pa);
  await abrirComTempoReal(page, '/participacoes');
  await expect(pedidoNaLista(page, aceitar).locator('.estado')).toHaveText('Pendente');

  // Passo 1: o condutor aceita pela API; sem recarregar, «Aceite» em 5 s ou menos.
  await decidirPedido(cd, pedidoAceitar, 'aceitar');
  await expect(pedidoNaLista(page, aceitar).locator('.estado')).toHaveText('Aceite', {
    timeout: CINCO_SEGUNDOS,
  });

  // Passo 2: rejeita o outro; «Rejeitada» em 5 s ou menos.
  await decidirPedido(cd, pedidoRejeitar, 'rejeitar');
  await expect(pedidoNaLista(page, rejeitar).locator('.estado')).toHaveText('Rejeitada', {
    timeout: CINCO_SEGUNDOS,
  });
});

test('ST-WEB-F006-03 — Atualização do condutor em 5 segundos', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await iniciarSessao(page, cd);
  await abrirComTempoReal(page, `/participacoes/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 2 }).first()).toContainText(viagem.origem);

  // Passo 1: PA submete o pedido pela API; sem recarregar, aparece em 5 s ou menos.
  await pedirParticipacao(pa, viagem);
  await expect(page.locator('article.card').filter({ hasText: pa.nome })).toBeVisible({
    timeout: CINCO_SEGUNDOS,
  });
});

test('ST-WEB-F006-04 — Marcar notificações como lidas', async ({ page, abrirOutraPagina }) => {
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  const cd = await criarContaComNomeUnico('CD');
  for (const numero of [1, 2, 3]) await enviarMensagem(cd, pa, `Para PA ${numero}`);
  await enviarMensagem(cd, pb, 'Para PB');
  await iniciarSessao(page, pa);
  await abrirNotificacoes(page);
  await expect(page.getByText('3 por ler')).toBeVisible();
  const marcarUma = page.getByRole('button', { name: /^Marcar como lida/ });

  // Passos 1 e 2: marcar uma e recarregar: 1 lida e 2 por ler.
  await marcarUma.first().click();
  await expect(page.getByText('2 por ler')).toBeVisible();
  await page.reload();
  await expect(page.getByText('2 por ler')).toBeVisible();
  await expect(marcarUma).toHaveCount(2);

  // Passos 3 e 4: marcar todas e recarregar: todas lidas.
  await page.getByRole('button', { name: 'Marcar todas como lidas' }).click();
  await expect(page.getByText('0 por ler')).toBeVisible();
  await page.reload();
  await expect(page.getByText('0 por ler')).toBeVisible();
  await expect(marcarUma).toHaveCount(0);

  // Passo 5: a notificação de PB continua por ler.
  const paginaPb = await abrirOutraPagina();
  await iniciarSessao(paginaPb, pb);
  await abrirNotificacoes(paginaPb);
  await expect(paginaPb.getByText('1 por ler')).toBeVisible();
});

test('ST-WEB-F006-05 — Falha do canal de tempo real', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  // O hub fica bloqueado: cada ligação ao WebSocket é fechada logo (equivalente ao bloqueio por CDP).
  // Conta as tentativas, para provar que a página tentou ligar-se e foi mesmo bloqueada.
  let ligacoesBloqueadas = 0;
  await page.routeWebSocket(/\/hubs\/pedidos/, (ligacao) => {
    ligacoesBloqueadas += 1;
    void ligacao.close();
  });
  await iniciarSessao(page, cd);
  await expect
    .poll(() => ligacoesBloqueadas, { message: 'ligações ao hub bloqueadas' })
    .toBeGreaterThan(0);

  // Passo 1: PA submete o pedido pela API.
  await pedirParticipacao(pa, viagem);

  // Passo 2: as notificações mostram o pedido, sem erro bloqueante.
  await abrirNotificacoes(page);
  await expect(cartoes(page).filter({ hasText: 'Pedido recebido' })).toHaveCount(1);
  await esperarSemAlertas(page);
});

test('ST-WEB-F006-06 — Abrir a conversa a partir da notificação de nova mensagem', async ({
  page,
}) => {
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  const t3 = await criarContaComNomeUnico('T3');
  await enviarMensagem(pb, pa, `De PB ${sufixoUnico()}`);
  await enviarMensagem(t3, pa, `De T3 ${sufixoUnico()}`);
  const [deT3, dePb] = await notificacoesDe(pa);
  await iniciarSessao(page, pa);

  // Passos 1 e 2: a notificação mais antiga (a de PB) é a segunda da lista.
  await abrirNotificacoes(page);
  await cartoes(page).nth(1).getByRole('link', { name: 'Abrir conversa' }).click();

  await expect(page).toHaveURL(new RegExp(`/mensagens\\?destinatario=${idDe(pb)}`));
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(pb.nome);
  const conversa = page.locator('[aria-live="polite"]');
  await expect(conversa.getByText(/^De PB /)).toBeVisible();
  await expect(conversa.getByText(/^De T3 /)).toHaveCount(0);
  // A notificação de PB fica lida; a de T3 continua por ler.
  await expect.poll(async () => (await lida(pa, dePb.id)) && !(await lida(pa, deT3.id))).toBe(true);
});

/** Diz se a notificação `id` de `conta` já está lida, pela API. */
async function lida(conta: Conta, id: string): Promise<boolean> {
  const notificacao = (await notificacoesDe(conta)).find((n) => n.id === id);
  return !!notificacao?.lidaEm;
}

test('ST-WEB-F006-06 — Abrir a conversa a partir da notificação de nova mensagem (variante, aviso)', async ({
  page,
}) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  await publicarAviso(cd, viagem, `Aviso ${sufixoUnico()}`);
  const aviso = (await notificacoesDe(pa)).find((n) => n.tipo === 'Aviso');
  if (!aviso) throw new Error('Preparação falhou: PA não recebeu o aviso.');
  await iniciarSessao(page, pa);

  // «Consultar viagem» na notificação por ler abre o detalhe e marca-a como lida.
  await abrirNotificacoes(page);
  const cartaoAviso = cartoes(page).filter({ hasText: 'Aviso do condutor' });
  await cartaoAviso.getByRole('link', { name: 'Consultar viagem' }).click();
  await expect(page).toHaveURL(new RegExp(`/pesquisa/${viagem.id}$`));
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect.poll(() => lida(pa, aviso.id)).toBe(true);

  // Já lida, abrir de novo não volta a marcá-la (nenhum pedido de leitura).
  await abrirNotificacoes(page);
  const pedidos = observarPedidosApi(page);
  await cartaoAviso.getByRole('link', { name: 'Consultar viagem' }).click();
  await expect(page).toHaveURL(new RegExp(`/pesquisa/${viagem.id}$`));
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  expect(pedidos.filter((pedido) => pedido.includes('/ler'))).toEqual([]);
});

test('ST-WEB-F006-07 — O aviso fica nas notificações depois de cancelar', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  const aviso = `Aviso único ${sufixoUnico()}`;
  await publicarAviso(cd, viagem, aviso);
  await iniciarSessao(page, pa);
  const cartaoAviso = cartoes(page).filter({ hasText: 'Aviso do condutor' });

  // Passo 1: a notificação Aviso com o texto.
  await abrirNotificacoes(page);
  await expect(cartaoAviso).toContainText(aviso);

  // Passo 2: cancelar a participação.
  await page.goto('/participacoes');
  aceitarConfirmacao(page);
  await pedidoNaLista(page, viagem)
    .getByRole('button', { name: /^Cancelar pedido/ })
    .click();
  await expect(pedidoNaLista(page, viagem).locator('.estado')).toHaveText('Cancelada');

  // Passo 3: o aviso continua nas notificações.
  await abrirNotificacoes(page);
  await expect(cartaoAviso).toContainText(aviso);

  // Passo 4: os detalhes da viagem já não oferecem os avisos e o texto não aparece.
  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.getByRole('link', { name: 'Avisos da viagem' })).toHaveCount(0);
  await expect(page.getByText(aviso)).toHaveCount(0);

  // Nem pelo endereço direto dos avisos: a API recusa-os (alerta) e o texto não aparece.
  await page.goto(`/avisos/${viagem.id}`);
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toBeVisible();
  await expect(page.getByText(aviso)).toHaveCount(0);
});
