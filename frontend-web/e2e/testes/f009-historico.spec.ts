/**
 * Testes de sistema do frontend web, F009 — histórico (especificação m4, §5.9, ST-WEB-F009-01 a
 * 05). Cada teste cria as suas contas, viagens e pedidos.
 *
 * Página: `/historico`, com seis listas (viagens como condutor e como passageiro, pedidos efetuados
 * e recebidos, notificações e avisos), 20 registos por página, com a página no endereço.
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { prepararSeisNotificacoes } from '../utilitarios/comunicacao';
import { criarContaComNomeUnico } from '../utilitarios/contas';
import { aceitarConfirmacao, esperarAlerta, iniciarSessao } from '../utilitarios/pagina';
import {
  aceitarPedido,
  criarViagem,
  criarViagemConcluida,
  criarViagemIndisponivel,
  decidirPedido,
  indisponibilizar,
  passageiroAceite,
  pedirParticipacao,
  Viagem,
} from '../utilitarios/viagens';

/** Abre o histórico e espera pela primeira resposta (as listas já estão à vista). */
async function abrirHistorico(page: Page, endereco = '/historico'): Promise<void> {
  await page.goto(endereco);
  await expect(page.getByRole('heading', { name: 'Viagens como condutor' })).toBeVisible();
}

/**
 * Parágrafos de uma secção do histórico: os `<p>` cujo título anterior mais próximo é `titulo`.
 * São as linhas dos pedidos, notificações e avisos, e o texto de uma lista vazia.
 */
const linhasDaSecao = (page: Page, titulo: string) =>
  page.locator(`xpath=//p[preceding-sibling::h2[1][normalize-space()="${titulo}"]]`);

/** Entradas de uma das duas listas de viagens (condutor ou passageiro), pelo título da lista. */
const entradasDaLista = (page: Page, lista: string) =>
  page.locator(`xpath=//ul[preceding-sibling::h2[1][normalize-space()="${lista}"]]/li`);

/** Entrada de uma viagem numa das duas listas de viagens, pelo título da lista e pela origem. */
const viagemNaLista = (page: Page, lista: string, viagem: Viagem) =>
  entradasDaLista(page, lista).filter({ hasText: viagem.origem });

test('ST-WEB-F009-01 — Histórico do condutor', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const ativa = await criarViagem(cd);
  const concluida = await criarViagemConcluida(cd, await criarContaComNomeUnico('PA'));
  const indisponivel = await criarViagemIndisponivel(cd);
  await iniciarSessao(page, cd);

  await abrirHistorico(page);

  const lista = 'Viagens como condutor';
  await expect(viagemNaLista(page, lista, ativa).locator('.estado')).toHaveText('Ativa');
  await expect(viagemNaLista(page, lista, concluida).locator('.estado')).toHaveText('Concluída');
  await expect(viagemNaLista(page, lista, indisponivel).locator('.estado')).toHaveText(
    'Indisponibilizada',
  );
});

test('ST-WEB-F009-01 — Histórico do condutor (variante, a página fica no endereço)', async ({
  page,
}) => {
  const cd = await criarContaComNomeUnico('CD');
  // 21 viagens dão duas páginas de 20.
  for (let numero = 1; numero <= 21; numero++) await criarViagem(cd);
  await iniciarSessao(page, cd);
  await abrirHistorico(page);
  await expect(page.getByText('Página 1 de 2')).toBeVisible();

  await page.getByRole('button', { name: 'Seguinte' }).click();
  await expect(page).toHaveURL(/[?&]pagina=2/);
  await expect(page.getByText('Página 2 de 2')).toBeVisible();

  await page.reload();
  await expect(page.getByText('Página 2 de 2')).toBeVisible();
});

test('ST-WEB-F009-02 — Histórico do passageiro', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  // Aceite numa viagem Ativa, numa Concluída, numa que depois cancelou e numa depois indisponibilizada.
  const ativa = await criarViagem(cd);
  await passageiroAceite(cd, pa, ativa);
  const concluida = await criarViagemConcluida(cd, pa);
  const cancelada = await criarViagem(cd);
  await decidirPedido(pa, await passageiroAceite(cd, pa, cancelada), 'cancelar');
  const indisponivel = await criarViagem(cd);
  await passageiroAceite(cd, pa, indisponivel);
  await indisponibilizar(cd, indisponivel);
  // Pedido rejeitado noutra viagem.
  const rejeitada = await criarViagem(cd);
  await decidirPedido(cd, await pedirParticipacao(pa, rejeitada), 'rejeitar');
  await iniciarSessao(page, pa);

  await abrirHistorico(page);

  // 4 entradas, cada uma com o estado da viagem e o da participação.
  const lista = 'Viagens como passageiro';
  await expect(entradasDaLista(page, lista)).toHaveCount(4);
  const esperadas: [Viagem, string, RegExp][] = [
    [ativa, 'Ativa', /participação Aceite/],
    [concluida, 'Concluída', /participação Aceite/],
    [cancelada, 'Ativa', /participação Cancelada/],
    // A indisponibilização cancela as participações aceites (RF-F002-10).
    [indisponivel, 'Indisponibilizada', /participação Cancelada/],
  ];
  for (const [viagem, estado, participacao] of esperadas) {
    const entrada = viagemNaLista(page, lista, viagem);
    await expect(entrada.locator('.estado')).toHaveText(estado);
    await expect(entrada).toContainText(participacao);
  }
  // A viagem do pedido rejeitado não aparece.
  await expect(viagemNaLista(page, lista, rejeitada)).toHaveCount(0);
});

test('ST-WEB-F009-03 — Histórico de pedidos', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  // Pedidos de PA: um pendente e um rejeitado.
  const pendente = await criarViagem(cd);
  await pedirParticipacao(pa, pendente);
  const rejeitada = await criarViagem(cd);
  await decidirPedido(cd, await pedirParticipacao(pa, rejeitada), 'rejeitar');
  // Pedido recebido por PA, aceite, numa viagem própria.
  const propria = await criarViagem(pa);
  await aceitarPedido(pa, await pedirParticipacao(await criarContaComNomeUnico('PB'), propria));
  await iniciarSessao(page, pa);

  await abrirHistorico(page);

  const efetuados = linhasDaSecao(page, 'Pedidos efetuados');
  await expect(efetuados).toHaveCount(2);
  await expect(efetuados.filter({ hasText: pendente.origem })).toContainText('· Pendente ·');
  await expect(efetuados.filter({ hasText: rejeitada.origem })).toContainText('· Rejeitada ·');
  const recebidos = linhasDaSecao(page, 'Pedidos recebidos');
  await expect(recebidos).toHaveCount(1);
  await expect(recebidos.filter({ hasText: propria.origem })).toContainText('· Aceite ·');
});

test('ST-WEB-F009-04 — Notificações e avisos no histórico', async ({ page }) => {
  const pa = await criarContaComNomeUnico('PA');
  const { viagemAceite, aviso } = await prepararSeisNotificacoes(pa);
  await iniciarSessao(page, pa);
  const titulos = [
    'Pedido recebido',
    'Pedido aceite',
    'Pedido rejeitado',
    'Alteração da viagem',
    'Aviso do condutor',
    'Nova mensagem',
  ];

  // Passo 1: as notificações dos seis tipos e o aviso.
  await abrirHistorico(page);
  const notificacoes = linhasDaSecao(page, 'Notificações');
  for (const titulo of titulos) {
    await expect(notificacoes.filter({ hasText: `${titulo}:` })).toHaveCount(1);
  }
  await expect(linhasDaSecao(page, 'Avisos').filter({ hasText: aviso })).toHaveCount(1);

  // Passo 2: cancelar a participação na viagem do aviso.
  await page.goto('/participacoes');
  const pedido = page.locator('li.item-viagem').filter({ hasText: viagemAceite.origem });
  aceitarConfirmacao(page);
  await pedido.getByRole('button', { name: /^Cancelar pedido/ }).click();
  await expect(pedido.locator('.estado')).toHaveText('Cancelada');

  // Passo 3: o aviso continua no histórico.
  await abrirHistorico(page);
  await expect(linhasDaSecao(page, 'Avisos').filter({ hasText: aviso })).toHaveCount(1);
});

test('ST-WEB-F009-05 — Histórico vazio e falha ao carregar', async ({ page, context }) => {
  await iniciarSessao(page, await criarContaComNomeUnico('T3'));

  // Passo 1: ainda não há viagens nem pedidos.
  await abrirHistorico(page);
  for (const lista of ['Viagens como condutor', 'Viagens como passageiro']) {
    await expect(linhasDaSecao(page, lista)).toHaveText(['Sem viagens.']);
  }
  for (const secao of ['Pedidos efetuados', 'Pedidos recebidos']) {
    await expect(linhasDaSecao(page, secao)).toHaveText(['Sem registos.']);
  }

  // Passo 2: AUX-10 (a rede do browser cai) e recarregar os dados.
  await context.setOffline(true);
  await page.getByRole('button', { name: 'Atualizar histórico' }).click();
  await esperarAlerta(
    page,
    'Não foi possível contactar o servidor. Verifica a ligação e tenta novamente.',
  );
  // A opção de tentar novamente continua disponível.
  await expect(page.getByRole('button', { name: 'Atualizar histórico' })).toBeEnabled();
});
