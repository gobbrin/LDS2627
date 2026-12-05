/**
 * Testes de sistema do frontend web, F008 — mapas, rotas e estimativa de custo (especificação m4,
 * §5.8, ST-WEB-F008-01 a 06). Cada teste cria as suas contas e viagens.
 *
 * Página: o detalhe da viagem (`/pesquisa/:id`), com a distância, a duração e o custo indicativo no
 * cabeçalho, o mapa (Leaflet: linha da rota e marcadores numerados) e a lista dos pontos. Os mapas
 * são falsos (README do e2e): a rota direta tem 1 km e 2 h; a linha da rota passa pelos pontos de
 * cada viagem, com um ponto desviado a meio de cada troço (nunca é uma reta). A HERE real fica para
 * a verificação manual, fora do registo dos cenários (decisão de 01/12).
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { pedirApiComSucesso } from '../utilitarios/api';
import { falharMapas } from '../utilitarios/canal-de-teste';
import { Conta, criarContaComNomeUnico, idDe, tokenDe } from '../utilitarios/contas';
import { distancia, duracao } from '../utilitarios/datas';
import { esperarRespostaApi, iniciarSessao } from '../utilitarios/pagina';
import {
  criarViagem,
  decidirPedido,
  passageiroAceite,
  Pontos,
  Viagem,
} from '../utilitarios/viagens';

/** Pontos próprios de PA: recolha e saída diferentes das da viagem. */
function pontosDePa(viagem: Viagem): Pontos {
  return { recolha: `Maia ${viagem.sufixo}`, destino: `Famalicão ${viagem.sufixo}` };
}

/** Abre o detalhe da viagem e espera que a rota acabe de carregar (mapa ou erro à vista). */
async function abrirDetalhe(page: Page, viagem: Viagem): Promise<void> {
  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.getByText('A carregar a rota…')).toHaveCount(0);
}

/** Marcadores do mapa (um por ponto da rota, com o número no círculo). */
const marcadores = (page: Page) => page.locator('.leaflet-marker-icon.marcador-ponto');

/** O que a página recebe de `GET /rotas/viagens/{id}` e os testes usam. */
interface RotaRecebida {
  /** Linha da rota: pares [latitude, longitude]. */
  geometria: number[][];
  geometriaAproximada: boolean;
  /** Pontos que esta pessoa pode ver, pela ordem da rota. */
  pontosOrdenados: { local: string; latitude: number; longitude: number }[];
}

/**
 * Abre o detalhe da viagem e devolve a rota que a página recebeu da API, depois de verificar que o
 * mapa desenhou a linha e que ela não é uma reta (mais de dois pares e `geometriaAproximada` falso).
 * Compara-se a linha recebida e não o desenho no ecrã, que depende do enquadramento (o mapa
 * ajusta-se aos marcadores de cada pessoa).
 */
async function abrirDetalheELerRota(page: Page, viagem: Viagem): Promise<RotaRecebida> {
  const resposta = esperarRespostaApi(page, 'GET', new RegExp(`/rotas/viagens/${viagem.id}$`));
  await abrirDetalhe(page, viagem);
  const rota = (await (await resposta).json()) as RotaRecebida;
  await expect(page.locator('.leaflet-overlay-pane path')).toHaveCount(1);
  expect(rota.geometriaAproximada).toBe(false);
  expect(rota.geometria.length).toBeGreaterThan(2);
  return rota;
}

test('ST-WEB-F008-01 — Rota da viagem num mapa', async ({ page }) => {
  const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
  await iniciarSessao(page, await criarContaComNomeUnico('T3'));

  await abrirDetalhe(page, viagem);

  // O mapa visível, com a linha da rota e os marcadores 1 (origem) e 2 (destino).
  await expect(page.getByRole('region', { name: /^Mapa com a rota/ })).toBeVisible();
  await expect(page.locator('.leaflet-overlay-pane path')).toHaveCount(1);
  await expect(marcadores(page)).toHaveText(['1', '2']);
  await expect(marcadores(page).nth(0)).toHaveAttribute(
    'aria-label',
    `1. Partida: ${viagem.origem}`,
  );
  await expect(marcadores(page).nth(1)).toHaveAttribute(
    'aria-label',
    `2. Destino: ${viagem.destino}`,
  );
});

test('ST-WEB-F008-02 — Distância e duração', async ({ page }) => {
  const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
  const t3 = await criarContaComNomeUnico('T3');
  const rota = (await pedirApiComSucesso(
    'GET',
    `/rotas/viagens/${viagem.id}`,
    200,
    undefined,
    tokenDe(t3),
  )) as { distanciaTotalKm: number; duracaoTotalMinutos: number };
  await iniciarSessao(page, t3);

  await abrirDetalhe(page, viagem);

  // Os factos do cabeçalho são os da API.
  const factos = page.locator('.factos');
  await expect(factos.locator('div', { hasText: /distância$/ }).locator('strong')).toHaveText(
    distancia(rota.distanciaTotalKm),
  );
  await expect(
    factos.locator('div', { hasText: /duração aproximada$/ }).locator('strong'),
  ).toHaveText(duracao(rota.duracaoTotalMinutos));
});

/**
 * Com a sessão de `conta`, abre o mapa da viagem e devolve os nomes dos marcadores (por exemplo
 * «2. Recolha de passageiro: Maia 1a2b3c4d»), pela ordem do mapa.
 */
async function nomesDosMarcadores(page: Page, conta: Conta, viagem: Viagem): Promise<string[]> {
  await iniciarSessao(page, conta);
  await abrirDetalhe(page, viagem);
  await expect(marcadores(page).first()).toBeVisible();
  const nomes: string[] = [];
  for (const marcador of await marcadores(page).all()) {
    nomes.push((await marcador.getAttribute('aria-label')) ?? '');
  }
  return nomes;
}

test('ST-WEB-F008-03 — Pontos visíveis conforme o acesso', async ({ page, abrirOutraPagina }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  const pontos = pontosDePa(viagem);
  await passageiroAceite(cd, pa, viagem, pontos);
  const comPontosDePa = [
    `1. Partida: ${viagem.origem}`,
    `2. Recolha de passageiro: ${pontos.recolha}`,
    `3. Saída de passageiro: ${pontos.destino}`,
    `4. Destino: ${viagem.destino}`,
  ];

  // Passos 1 e 2: CD e PA veem os pontos de PA no mapa.
  expect(await nomesDosMarcadores(page, cd, viagem)).toEqual(comPontosDePa);
  const paginaPa = await abrirOutraPagina();
  expect(await nomesDosMarcadores(paginaPa, pa, viagem)).toEqual(comPontosDePa);

  // Passo 3: T3 vê apenas a origem e o destino.
  const paginaT3 = await abrirOutraPagina();
  const t3 = await criarContaComNomeUnico('T3');
  expect(await nomesDosMarcadores(paginaT3, t3, viagem)).toEqual([
    `1. Partida: ${viagem.origem}`,
    `2. Destino: ${viagem.destino}`,
  ]);
  await expect(paginaT3.getByText(pontos.recolha ?? '')).toHaveCount(0);
});

test('ST-WEB-F008-04 — Estimativa de custo', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  await passageiroAceite(cd, pa, viagem);
  // Distância D conhecida e o preço por km configurado (0,10 €), lidos da API.
  const detalhes = (await pedirApiComSucesso(
    'GET',
    `/viagens/${viagem.id}`,
    200,
    undefined,
    tokenDe(pa),
  )) as {
    estimativaCusto: { distanciaKm: number; precoPorKm: number; custoPorParticipante: number };
  };
  const custo = detalhes.estimativaCusto;
  expect(custo.precoPorKm).toBe(0.1);
  // D × 0,10 ÷ 2 (condutor e PA), arredondado a cêntimos como na API.
  const esperado = Math.round(((custo.distanciaKm * 0.1) / 2) * 100) / 100;
  expect(custo.custoPorParticipante).toBe(esperado);
  await iniciarSessao(page, pa);

  await abrirDetalhe(page, viagem);

  const valor = esperado.toLocaleString('pt-PT', { style: 'currency', currency: 'EUR' });
  await expect(page.getByText(/^\s*Custo indicativo:/)).toContainText(`${valor} por participante`);
  await expect(page.getByText(/valor indicativo/i)).toBeVisible();
  // Nenhuma ação de pagamento.
  await expect(page.getByRole('button', { name: /pag(ar|amento)/i })).toHaveCount(0);
  await expect(page.getByRole('link', { name: /pag(ar|amento)/i })).toHaveCount(0);
});

test('ST-WEB-F008-05 — Serviço de mapas indisponível na rota e no custo', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  const participacao = await passageiroAceite(cd, pa, viagem, pontosDePa(viagem));
  // PA cancela com os mapas em baixo (AUX-08): a rota fica por recalcular. Os mapas continuam em
  // baixo, agora também para CD, até ao fim do teste.
  await falharMapas(idDe(pa), true);
  await falharMapas(idDe(cd), true);
  try {
    await decidirPedido(pa, participacao, 'cancelar');
    await iniciarSessao(page, cd);

    // Passo 1: detalhes e mapa.
    await abrirDetalhe(page, viagem);
    await expect(
      page.getByRole('alert').filter({ hasText: 'A rota está indisponível' }),
    ).toBeVisible();
    // Passo 2: estimativa de custo.
    await expect(page.getByText(/^\s*Custo indicativo:/)).toContainText(/indispon/i);
    // Os restantes detalhes continuam visíveis.
    await expect(page.getByRole('link', { name: cd.nome })).toBeVisible();
    await expect(page.getByText(/lugares? disponíve/)).toBeVisible();
  } finally {
    await falharMapas(idDe(pa), false);
    await falharMapas(idDe(cd), false);
  }
});

test('ST-WEB-F008-06 — A mesma linha do mapa para todos', async ({ page, abrirOutraPagina }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  const pontos = pontosDePa(viagem);
  await passageiroAceite(cd, pa, viagem, pontos);

  // Passo 1: CD vê a linha e o marcador da recolha de PA. A linha é a desta viagem: passa pelos
  // quatro pontos (origem, recolha e saída de PA, destino).
  await iniciarSessao(page, cd);
  const rotaDoCondutor = await abrirDetalheELerRota(page, viagem);
  await expect(marcadores(page).filter({ hasText: '2' })).toHaveAttribute(
    'aria-label',
    `2. Recolha de passageiro: ${pontos.recolha}`,
  );
  expect(rotaDoCondutor.pontosOrdenados).toHaveLength(4);
  for (const ponto of rotaDoCondutor.pontosOrdenados)
    expect(rotaDoCondutor.geometria).toContainEqual([ponto.latitude, ponto.longitude]);

  // Passo 2: T3 vê a mesma linha, só com a origem e o destino, sem o local da recolha.
  const paginaT3 = await abrirOutraPagina();
  await iniciarSessao(paginaT3, await criarContaComNomeUnico('T3'));
  const rotaDoTerceiro = await abrirDetalheELerRota(paginaT3, viagem);
  expect(rotaDoTerceiro.geometria).toEqual(rotaDoCondutor.geometria);
  await expect(marcadores(paginaT3)).toHaveCount(2);
  await expect(paginaT3.getByText(pontos.recolha ?? '')).toHaveCount(0);
});
