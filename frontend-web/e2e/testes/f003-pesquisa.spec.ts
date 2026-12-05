/**
 * Testes de sistema do frontend web, F003 — pesquisa e consulta de viagens (especificação m4,
 * §5.3, ST-WEB-F003-01 a 08). Cada teste cria as suas contas e viagens.
 *
 * A base de dados de teste é a mesma para toda a suite, por isso a pesquisa sem filtros também
 * devolve viagens de outros testes: o teste percorre as páginas de resultados (20 por página).
 */
import { randomUUID } from 'node:crypto';
import { Locator, Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { Conta, criarContaComNomeUnico, criarContaConfirmada, idDe } from '../utilitarios/contas';
import {
  dataDaquiADias,
  diaPorExtenso,
  distancia,
  duracao,
  horaEmPortugal,
  instanteEmPortugal,
  partidaComoNaPagina,
} from '../utilitarios/datas';
import { esperarAlerta, iniciarSessao } from '../utilitarios/pagina';
import {
  avaliarCondutor,
  consultarViagem,
  criarViagem,
  criarViagemCheia,
  criarViagemIndisponivel,
  criarViagemPartida,
  passageiroAceite,
  sufixoUnico,
  Viagem,
} from '../utilitarios/viagens';

/** Filtros do formulário da pesquisa. */
interface Filtros {
  origem?: string;
  destino?: string;
  data?: string;
  hora?: string;
}

/** Abre `/pesquisa`, preenche os filtros indicados e prime «Pesquisar». */
async function pesquisar(page: Page, filtros: Filtros = {}): Promise<void> {
  await page.goto('/pesquisa');
  for (const [campo, valor] of Object.entries(filtros)) await page.locator(`#${campo}`).fill(valor);
  await page.getByRole('button', { name: 'Pesquisar' }).click();
  await esperarResultados(page);
}

/** Espera que a pesquisa termine (aparece o número de viagens encontradas ou o texto sem resultados). */
async function esperarResultados(page: Page): Promise<void> {
  await expect(
    page.getByRole('status').filter({ hasText: /encontradas?|Nenhuma viagem|Não há viagens/ }),
  ).toBeVisible();
}

/** Resultados da pesquisa (cada viagem é um `li.viagem`). */
const resultados = (page: Page) => page.locator('li.viagem');

/** Resultado de uma viagem, pela origem (única por causa do sufixo). */
const resultadoDe = (page: Page, viagem: Viagem): Locator =>
  resultados(page).filter({ hasText: viagem.origem });

/** Origens das viagens mostradas, pela ordem do ecrã. */
async function origensMostradas(page: Page, viagens: Viagem[]): Promise<string[]> {
  const textos = await resultados(page).allTextContents();
  return textos.flatMap((texto) =>
    viagens.filter((v) => texto.includes(v.origem)).map((v) => v.origem),
  );
}

test('ST-WEB-F003-01 — Pesquisar sem filtros', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaConfirmada('PA');
  await avaliarCondutor(condutor, passageiro, 4); // classificação média conhecida: 4,0
  const futura = await criarViagem(condutor);
  const cheia = await criarViagemCheia(condutor, await criarContaConfirmada('PB'));
  const indisponivel = await criarViagemIndisponivel(condutor);
  const partida = await criarViagemPartida(condutor);
  const detalhes = await consultarViagem(condutor, futura.id);
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await pesquisar(page);

  // Percorre as páginas: a V-FUT aparece numa delas e as outras três em nenhuma.
  let encontrada = false;
  for (let pagina = 1; ; pagina++) {
    await expect(page).toHaveURL(new RegExp(`pagina=${pagina}`));
    await esperarResultados(page);
    for (const ausente of [cheia, indisponivel, partida])
      await expect(resultadoDe(page, ausente)).toHaveCount(0);
    if ((await resultadoDe(page, futura).count()) === 1) {
      encontrada = true;
      await verificarResultadoDaFutura(page, futura, condutor, detalhes.duracaoMinutos ?? 0);
    }
    const seguinte = page.getByRole('button', { name: 'Seguinte' });
    if ((await seguinte.count()) === 0 || (await seguinte.isDisabled())) break;
    await seguinte.click();
    // A página só muda de número quando os resultados novos chegam.
    await expect(page.getByText(`Página ${pagina + 1}`, { exact: true })).toBeVisible();
  }
  expect(encontrada, 'a V-FUT aparece nos resultados').toBe(true);
});

/** Os dados de ST-WEB-F003-01 no resultado da V-FUT. */
async function verificarResultadoDaFutura(
  page: Page,
  futura: Viagem,
  condutor: Conta,
  duracaoMinutos: number,
): Promise<void> {
  const resultado = resultadoDe(page, futura);
  await expect(resultado).toContainText(futura.destino);
  await expect(resultado).toContainText(horaEmPortugal(futura.partidaEm));
  // A data é o cabeçalho do dia, por cima do grupo onde está a viagem.
  const dia = page
    .locator('h2.dia', { hasText: diaPorExtenso(futura.partidaEm) })
    .locator('xpath=following-sibling::ul[1]');
  await expect(dia.locator('li.viagem', { hasText: futura.origem })).toHaveCount(1);
  await expect(resultado).toContainText(`cerca de ${duracao(duracaoMinutos)}`);
  await expect(resultado).toContainText('3 lugares disponíveis');
  await expect(resultado).toContainText('0 pontos adicionais');
  const perfil = resultado.getByRole('link', { name: condutor.nome, exact: true });
  await expect(perfil).toHaveAttribute('href', `/utilizadores/${idDe(condutor)}`);
  await expect(resultado).toContainText('Classificação 4,0');
}

/** Viagens de ST-WEB-F003-02: Porto — ESTG → Famalicão e Braga → Guimarães, com o mesmo sufixo. */
async function viagensPortoEBraga(condutor: Conta, sufixo: string) {
  const porto = await criarViagem(condutor, {
    origem: `Porto — ESTG ${sufixo}`,
    destino: `Famalicão ${sufixo}`,
  });
  const braga = await criarViagem(condutor, {
    origem: `Braga ${sufixo}`,
    destino: `Guimarães ${sufixo}`,
  });
  return { porto, braga };
}

test('ST-WEB-F003-02 — Pesquisar por origem e destino (caso A, origem porto)', async ({ page }) => {
  const sufixo = sufixoUnico();
  const { porto, braga } = await viagensPortoEBraga(await criarContaConfirmada('CD'), sufixo);
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  // A origem em minúsculas, com o sufixo, para não apanhar as viagens de outros testes.
  await pesquisar(page, { origem: `porto — estg ${sufixo}` });

  expect(await origensMostradas(page, [porto, braga])).toEqual([porto.origem]);
  await expect(resultados(page)).toHaveCount(1);

  // Variante (RC23-10): os filtros e a página ficam no endereço; recarregar mantém os resultados.
  const endereco = new URL(page.url());
  expect(endereco.searchParams.get('origem')).toBe(`porto — estg ${sufixo}`);
  expect(endereco.searchParams.get('pagina')).toBe('1');
  await page.reload();
  await esperarResultados(page);
  await expect(resultados(page)).toHaveCount(1);
  await expect(resultadoDe(page, porto)).toHaveCount(1);
  // A partir do detalhe, «Voltar à pesquisa» repõe os filtros e a página.
  await resultadoDe(page, porto).getByRole('link').first().click();
  await expect(page).toHaveURL(new RegExp(`/pesquisa/${porto.id}$`));
  await page.getByRole('link', { name: 'Voltar à pesquisa' }).click();
  await esperarResultados(page);
  expect(new URL(page.url()).search).toBe(endereco.search);
  await expect(page.locator('#origem')).toHaveValue(`porto — estg ${sufixo}`);
  await expect(resultados(page)).toHaveCount(1);
  await expect(resultadoDe(page, porto)).toHaveCount(1);
});

test('ST-WEB-F003-02 — Pesquisar por origem e destino (caso B, destino famalicao)', async ({
  page,
}) => {
  const sufixo = sufixoUnico();
  const { porto, braga } = await viagensPortoEBraga(await criarContaConfirmada('CD'), sufixo);
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await pesquisar(page, { destino: `famalicao ${sufixo}` });

  expect(await origensMostradas(page, [porto, braga])).toEqual([porto.origem]);
  await expect(resultados(page)).toHaveCount(1);
});

test('ST-WEB-F003-02 — Pesquisar por origem e destino (caso C, porto e guimaraes)', async ({
  page,
}) => {
  const sufixo = sufixoUnico();
  await viagensPortoEBraga(await criarContaConfirmada('CD'), sufixo);
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await pesquisar(page, { origem: `porto — estg ${sufixo}`, destino: `guimaraes ${sufixo}` });

  await expect(resultados(page)).toHaveCount(0);
});

/** Casos de ST-WEB-F003-03: filtros (além da origem com o sufixo) e viagens esperadas, por ordem. */
const casosDataHora = [
  { caso: 'A, data T + 2 dias', filtros: { data: 2 }, esperadas: ['dia2-09', 'dia2-15'] },
  { caso: 'B, hora 12:00 sem data', filtros: { hora: '12:00' }, esperadas: ['dia2-15', 'dia3-15'] },
  {
    caso: 'C, data T + 2 dias e hora 12:00',
    filtros: { data: 2, hora: '12:00' },
    esperadas: ['dia2-15'],
  },
];

for (const { caso, filtros, esperadas } of casosDataHora) {
  test(`ST-WEB-F003-03 — Pesquisar por data e hora (caso ${caso})`, async ({ page }) => {
    const condutor = await criarContaConfirmada('CD');
    const sufixo = sufixoUnico();
    // Três viagens com o mesmo sufixo, criadas fora da ordem de partida.
    const horarios: Record<string, [number, string]> = {
      'dia3-15': [3, '15:00'],
      'dia2-15': [2, '15:00'],
      'dia2-09': [2, '09:00'],
    };
    const viagens: Record<string, Viagem> = {};
    for (const [nome, [dias, hora]] of Object.entries(horarios)) {
      viagens[nome] = await criarViagem(condutor, {
        origem: `Partida ${sufixo} ${nome}`,
        destino: `Chegada ${sufixo} ${nome}`,
        partidaEm: instanteEmPortugal(dataDaquiADias(dias), hora),
      });
    }
    await iniciarSessao(page, await criarContaConfirmada('T3'));

    await pesquisar(page, {
      origem: `Partida ${sufixo}`,
      ...(filtros.data ? { data: dataDaquiADias(filtros.data) } : {}),
      ...(filtros.hora ? { hora: filtros.hora } : {}),
    });

    const todas = Object.values(viagens);
    expect(await origensMostradas(page, todas)).toEqual(esperadas.map((n) => viagens[n].origem));
    await expect(resultados(page)).toHaveCount(esperadas.length);
  });
}

test('ST-WEB-F003-04 — Pesquisa sem resultados (caso A, origem inexistente)', async ({ page }) => {
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await pesquisar(page, { origem: `inexistente ${randomUUID()}` });

  await expect(resultados(page)).toHaveCount(0);
  await expect(
    page.getByRole('status').filter({
      hasText: 'Nenhuma viagem corresponde aos filtros. Experimenta mudar ou limpar os filtros.',
    }),
  ).toBeVisible();
});

test('ST-WEB-F003-04 — Pesquisa sem resultados (caso B, sem filtros e sem viagens)', async ({
  page,
}) => {
  await iniciarSessao(page, await criarContaConfirmada('T3'));
  // A base de dados de teste é partilhada pela suite e nunca está vazia: a resposta da pesquisa
  // é substituída por uma lista vazia, como a API a daria sem nenhuma viagem disponível.
  await page.route(/\/api\/v1\/pesquisa\/viagens/, (rota) =>
    rota.fulfill({
      status: 200,
      headers: { 'access-control-allow-origin': 'http://localhost:4200' },
      contentType: 'application/json',
      body: JSON.stringify({ total: 0, pagina: 1, tamanho: 20, viagens: [] }),
    }),
  );

  await pesquisar(page);

  await expect(resultados(page)).toHaveCount(0);
  await expect(
    page.getByRole('status').filter({ hasText: 'Não há viagens disponíveis neste momento.' }),
  ).toBeVisible();
});

test('ST-WEB-F003-05 — Consultar os detalhes de uma viagem', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  await avaliarCondutor(condutor, await criarContaConfirmada('PA'), 4);
  const viagem = await criarViagem(condutor);
  const detalhes = await consultarViagem(condutor, viagem.id);
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await pesquisar(page, { origem: viagem.origem });
  await resultadoDe(page, viagem).getByRole('link').first().click();

  await expect(page).toHaveURL(new RegExp(`/pesquisa/${viagem.id}$`));
  const cabeca = page.locator('.detalhe-cabeca');
  await expect(cabeca.locator('.estado')).toHaveText('Ativa');
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.destino);
  await expect(cabeca).toContainText(partidaComoNaPagina(viagem.partidaEm));
  await expect(cabeca).toContainText(distancia(detalhes.distanciaKm ?? 0));
  await expect(cabeca).toContainText(duracao(detalhes.duracaoMinutos ?? 0));
  await expect(cabeca).toContainText('3 lugares disponíveis');
  await expect(cabeca).toContainText('0 pontos adicionais');
  await expect(cabeca.getByRole('link', { name: condutor.nome, exact: true })).toHaveAttribute(
    'href',
    `/utilizadores/${idDe(condutor)}`,
  );
  await expect(cabeca).toContainText('Classificação 4,0');
  await expect(page.getByRole('region', { name: /^Mapa com a rota/ })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Pedir participação', exact: true })).toBeVisible();
});

test('ST-WEB-F003-06 — Detalhes de viagem inexistente ou não disponível (caso A, UUID sem viagem)', async ({
  page,
}) => {
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await page.goto(`/pesquisa/${randomUUID()}`);

  await esperarAlerta(page, 'Viagem não encontrada.');
  await expect(page.getByRole('heading', { level: 1 })).toHaveCount(0);
  await expect(page.getByText('Condutor:')).toHaveCount(0);
});

test('ST-WEB-F003-06 — Detalhes de viagem inexistente ou não disponível (caso B, V-IND)', async ({
  page,
}) => {
  const indisponivel = await criarViagemIndisponivel(await criarContaConfirmada('CD'));
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await page.goto(`/pesquisa/${indisponivel.id}`);

  await esperarAlerta(page, 'Viagem não encontrada.');
  await expect(page.getByRole('heading', { level: 1 })).toHaveCount(0);
  await expect(page.locator('body')).not.toContainText(indisponivel.origem);
  await expect(page.getByText('Condutor:')).toHaveCount(0);
});

/** `V-FUT` com `PA` e `PB` aceites, cada um com pontos próprios e nome único. */
async function viagemComDoisPassageiros() {
  const condutor = await criarContaConfirmada('CD');
  const pa = await criarContaComNomeUnico('PA');
  const pb = await criarContaComNomeUnico('PB');
  const viagem = await criarViagem(condutor);
  const pontosA = { recolha: `Maia ${viagem.sufixo}`, destino: `Famalicão ${viagem.sufixo}` };
  const pontosB = { recolha: `Trofa ${viagem.sufixo}`, destino: `Barcelos ${viagem.sufixo}` };
  await passageiroAceite(condutor, pa, viagem, pontosA);
  await passageiroAceite(condutor, pb, viagem, pontosB);
  return { condutor, pa, pb, viagem, pontosA, pontosB };
}

test('ST-WEB-F003-07 — Passageiros visíveis ao condutor e aos aceites', async ({
  page,
  abrirOutraPagina,
}) => {
  const { condutor, pa, pb, viagem, pontosA, pontosB } = await viagemComDoisPassageiros();
  const paginaPa = await abrirOutraPagina();

  for (const [quem, pagina, conta] of [
    ['condutor', page, condutor],
    ['passageira A', paginaPa, pa],
  ] as const) {
    await test.step(`com a sessão de ${quem}`, async () => {
      await iniciarSessao(pagina, conta);
      await pagina.goto(`/pesquisa/${viagem.id}`);
      const passageiros = pagina
        .getByRole('heading', { name: 'Passageiros aceites' })
        .locator('..');
      for (const [nome, pontos] of [
        [pa.nome, pontosA],
        [pb.nome, pontosB],
      ] as const) {
        const linha = passageiros.getByRole('listitem').filter({ hasText: nome });
        await expect(linha).toContainText(pontos.recolha);
        await expect(linha).toContainText(pontos.destino);
      }
    });
  }
});

test('ST-WEB-F003-08 — Passageiros ocultos a terceiros', async ({ page }) => {
  const { pa, pb, viagem, pontosA, pontosB } = await viagemComDoisPassageiros();
  await iniciarSessao(page, await criarContaConfirmada('T3'));

  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  // A rota entre a origem e o destino continua acessível (mapa e lista dos pontos).
  await expect(page.getByRole('region', { name: /^Mapa com a rota/ })).toBeVisible();
  const pontos = page.locator('.detalhe-pontos');
  await expect(pontos).toContainText(viagem.origem);
  await expect(pontos).toContainText(viagem.destino);

  const texto = page.locator('body');
  for (const oculto of [
    pa.nome,
    pb.nome,
    pontosA.recolha,
    pontosA.destino,
    pontosB.recolha,
    pontosB.destino,
  ])
    await expect(texto).not.toContainText(oculto);
});
