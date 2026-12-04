/**
 * Testes de sistema do frontend web, F007 — avaliações (especificação m4, §5.7, ST-WEB-F007-01 a
 * 09). Cada teste cria as suas contas e viagens concluídas (AUX-07).
 *
 * Onde se avalia: no histórico e no detalhe de uma viagem concluída («Avaliar participantes» abre
 * o formulário com o participante e a classificação de 1 a 5) e no perfil público da pessoa («A
 * tua avaliação»). O perfil mostra só a média e o número de avaliações.
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { pedirApiComSucesso } from '../utilitarios/api';
import { recuarPartida } from '../utilitarios/canal-de-teste';
import { Conta, criarContaComNomeUnico, idDe, tokenDe } from '../utilitarios/contas';
import {
  campoDaLista,
  esperarAlerta,
  esperarConfirmacao,
  iniciarSessao,
} from '../utilitarios/pagina';
import {
  avaliar,
  avaliarCondutor,
  criarViagem,
  criarViagemConcluida,
  passageiroAceite,
  Viagem,
} from '../utilitarios/viagens';

/** Número de avaliações recebidas por `avaliado`, lido pela API com a sessão de `quem`. */
async function totalDeAvaliacoes(quem: Conta, avaliado: Conta): Promise<number> {
  const caminho = `/avaliacoes/utilizadores/${idDe(avaliado)}`;
  const resumo = (await pedirApiComSucesso('GET', caminho, 200, undefined, tokenDe(quem))) as {
    totalAvaliacoes: number;
  };
  return resumo.totalAvaliacoes;
}

/**
 * Abre o histórico e, na viagem como passageiro, «Avaliar participantes»; escolhe o condutor no
 * formulário e espera que a avaliação própria (se houver) seja lida.
 */
async function abrirAvaliacaoNoHistorico(page: Page, viagem: Viagem, condutor: Conta) {
  await page.goto('/historico');
  const entrada = page.locator('li.item-viagem').filter({ hasText: viagem.origem });
  await entrada.getByRole('button', { name: 'Avaliar participantes' }).click();
  await escolherCondutor(page, condutor);
}

/** No formulário aberto, escolhe o condutor (a opção só existe depois de ler os participantes). */
async function escolherCondutor(page: Page, condutor: Conta) {
  const pessoa = page.locator('#pessoa');
  await expect(pessoa.locator('option', { hasText: condutor.nome })).toHaveCount(1);
  const leitura = page.waitForResponse((resposta) => resposta.url().endsWith('/minha'));
  await pessoa.selectOption({ label: condutor.nome });
  await leitura;
}

/** Abre o perfil público de `pessoa` e espera pelo bloco «A tua avaliação» já lido. */
async function abrirPerfil(page: Page, pessoa: Conta) {
  await page.goto(`/utilizadores/${idDe(pessoa)}`);
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(pessoa.nome);
  await expect(page.getByText('A carregar a tua avaliação…')).toHaveCount(0);
}

test('ST-WEB-F007-01 — Avaliar participante', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagemConcluida(cd, pa);
  await iniciarSessao(page, pa);

  // Passos 1 e 2: abrir a avaliação de CD, escolher 4 e submeter.
  await abrirAvaliacaoNoHistorico(page, viagem, cd);
  await page.locator('#classificacao').fill('4');
  await page.getByRole('button', { name: 'Publicar avaliação' }).click();
  await esperarConfirmacao(page, 'Avaliação guardada.');

  // Passo 3: o perfil de CD mostra «4,0 / 5».
  await abrirPerfil(page, cd);
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('4,0 / 5 (1 avaliação)');
});

test('ST-WEB-F007-01 — Avaliar participante (variante, a partir do detalhe da viagem)', async ({
  page,
}) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagemConcluida(cd, pa);
  await iniciarSessao(page, pa);

  await page.goto(`/pesquisa/${viagem.id}`);
  await page.getByRole('button', { name: 'Avaliar participantes' }).click();

  // O mesmo formulário: título, participante e classificação.
  await expect(page.getByRole('heading', { name: 'Avaliar participante' })).toBeVisible();
  await escolherCondutor(page, cd);
  await expect(page.locator('#classificacao')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Publicar avaliação' })).toBeVisible();
});

for (const valor of ['0', '6', '2.5']) {
  test(`ST-WEB-F007-02 — Classificação inválida (${valor.replace('.', ',')})`, async ({ page }) => {
    const cd = await criarContaComNomeUnico('CD');
    const pa = await criarContaComNomeUnico('PA');
    const viagem = await criarViagemConcluida(cd, pa);
    await iniciarSessao(page, pa);
    await abrirAvaliacaoNoHistorico(page, viagem, cd);

    await page.locator('#classificacao').fill(valor);
    await page.getByRole('button', { name: 'Publicar avaliação' }).click();

    // O erro fica junto do campo, que recebe o foco; não é um alerta.
    const erro = 'A classificação deve ser um número inteiro entre 1 e 5.';
    await expect(page.locator('#erro-classificacao')).toHaveText(erro);
    await expect(page.locator('#classificacao')).toBeFocused();
    await expect(page.getByRole('alert').filter({ hasText: erro })).toHaveCount(0);
    expect(await totalDeAvaliacoes(pa, cd)).toBe(0);
  });
}

test('ST-WEB-F007-03 — Avaliar antes de a viagem estar concluída', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  await iniciarSessao(page, pa);

  await page.goto(`/pesquisa/${viagem.id}`);

  // A ação não é oferecida (a página já carregou: o estado do pedido está à vista).
  await expect(page.getByText('O teu pedido nesta viagem está aceite.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Avaliar participantes' })).toHaveCount(0);
  expect(await totalDeAvaliacoes(pa, cd)).toBe(0);
});

test('ST-WEB-F007-04 — Avaliar sem ter participado', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const viagem = await criarViagemConcluida(cd, await criarContaComNomeUnico('PA'));
  const t3 = await criarContaComNomeUnico('T3');
  await iniciarSessao(page, t3);

  // Passo 1: a viagem não está no histórico.
  await page.goto('/historico');
  await expect(page.getByRole('heading', { name: 'Viagens como passageiro' })).toBeVisible();
  await expect(page.getByText(viagem.origem)).toHaveCount(0);

  // Passo 2: os detalhes pelo endereço.
  await page.goto(`/pesquisa/${viagem.id}`);
  await esperarAlerta(page, 'Viagem não encontrada.');

  // Passo 3: o perfil de CD explica que não viajaram juntos, sem formulário.
  await abrirPerfil(page, cd);
  await expect(
    page.getByText('Só podes avaliar esta pessoa depois de viajarem juntos.'),
  ).toBeVisible();
  await expect(page.getByRole('button', { name: /avaliação$/ })).toHaveCount(0);
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('Sem avaliações');
});

test('ST-WEB-F007-05 — Avaliação repetida', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagemConcluida(cd, pa);
  await iniciarSessao(page, pa);
  await abrirAvaliacaoNoHistorico(page, viagem, cd);

  // Entretanto, PA avalia CD pela API.
  await avaliar(pa, cd, viagem, 3);
  await page.locator('#classificacao').fill('2');
  await page.getByRole('button', { name: 'Publicar avaliação' }).click();

  await esperarAlerta(
    page,
    'Já existe uma avaliação deste utilizador. Pode alterar a avaliação existente.',
  );
  // O formulário mostra a avaliação atual e passa a «Alterar avaliação».
  await expect(page.getByText(/^\s*A tua avaliação atual: 3 em 5/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Alterar avaliação' })).toBeVisible();
});

test('ST-WEB-F007-06 — Alterar avaliação', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagemConcluida(cd, pa);
  await avaliar(pa, cd, viagem, 3);
  await iniciarSessao(page, pa);

  // Passo 1: o formulário mostra a classificação 3 dada antes.
  await abrirAvaliacaoNoHistorico(page, viagem, cd);
  await expect(page.getByText(/^\s*A tua avaliação atual: 3 em 5/)).toBeVisible();
  await expect(page.locator('#classificacao')).toHaveValue('3');

  // Passo 2: escolher 5 e submeter.
  await page.locator('#classificacao').fill('5');
  await page.getByRole('button', { name: 'Alterar avaliação' }).click();
  await esperarConfirmacao(page, 'Avaliação guardada.');

  // Passo 3: «5,0 / 5» e continua «1 avaliação».
  await abrirPerfil(page, cd);
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('5,0 / 5 (1 avaliação)');
});

test('ST-WEB-F007-07 — Avaliações recebidas são anónimas', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  // Uma viagem concluída com PA e PB aceites; cada um avalia CD.
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  await passageiroAceite(cd, pb, viagem, { recolha: `Lixa ${viagem.sufixo}`, destino: null });
  await recuarPartida(viagem.id);
  await pedirApiComSucesso('POST', `/viagens/${viagem.id}/concluir`, 204, undefined, tokenDe(cd));
  await avaliar(pa, cd, viagem, 4);
  await avaliar(pb, cd, viagem, 5);
  await iniciarSessao(page, await criarContaComNomeUnico('T3'));

  await abrirPerfil(page, cd);

  // A média e «2 avaliações», sem lista de valores e datas nem os nomes de quem avaliou.
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('4,5 / 5 (2 avaliações)');
  const texto = await page.locator('main').innerText();
  expect(texto).not.toContain(pa.nome);
  expect(texto).not.toContain(pb.nome);
  expect(texto).not.toMatch(/\d{2}\/\d{2}\/\d{4}/);
});

test('ST-WEB-F007-08 — Média com uma casa decimal', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  // Classificações 4 e 5, dadas por dois passageiros em duas viagens concluídas.
  await avaliarCondutor(cd, pa, 4);
  await avaliarCondutor(cd, await criarContaComNomeUnico('PB'), 5);
  const t3 = await criarContaComNomeUnico('T3');
  await iniciarSessao(page, pa);

  // Passo 1: o perfil de CD.
  await abrirPerfil(page, cd);
  await expect(campoDaLista(page, 'Avaliações')).toContainText('4,5 / 5');

  // Passo 2: o perfil de T3.
  await abrirPerfil(page, t3);
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('Sem avaliações');
});

test('ST-WEB-F007-09 — Avaliar a partir do perfil público', async ({ page, abrirOutraPagina }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  await criarViagemConcluida(cd, pa);
  await iniciarSessao(page, pa);
  const seletor = page.getByRole('combobox', { name: 'Classificação' });

  // Passo 1: ainda não avaliou; o formulário está à vista.
  await abrirPerfil(page, cd);
  await expect(page.getByText('Ainda não avaliaste esta pessoa.')).toBeVisible();
  await expect(seletor).toBeVisible();

  // Passo 2: 4 e «Publicar avaliação»: valor, média e número atualizados na própria página.
  await seletor.selectOption({ label: '4 de 5' });
  await page.getByRole('button', { name: 'Publicar avaliação' }).click();
  await expect(page.getByText(/^\s*A tua avaliação: 4 de 5/)).toBeVisible();
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('4,0 / 5 (1 avaliação)');

  // Passo 3: 5 e «Alterar avaliação»: novo valor e média, sem aumentar o número.
  await seletor.selectOption({ label: '5 de 5' });
  await page.getByRole('button', { name: 'Alterar avaliação' }).click();
  await expect(page.getByText(/^\s*A tua avaliação: 5 de 5/)).toBeVisible();
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('5,0 / 5 (1 avaliação)');

  // Passo 4: T3 nunca viajou com CD: explicação e nenhum formulário.
  const paginaTerceiro = await abrirOutraPagina();
  await iniciarSessao(paginaTerceiro, await criarContaComNomeUnico('T3'));
  await abrirPerfil(paginaTerceiro, cd);
  await expect(
    paginaTerceiro.getByText('Só podes avaliar esta pessoa depois de viajarem juntos.'),
  ).toBeVisible();
  await expect(paginaTerceiro.getByRole('combobox', { name: 'Classificação' })).toHaveCount(0);
});
