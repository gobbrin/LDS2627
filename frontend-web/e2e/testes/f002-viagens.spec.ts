/**
 * Testes de sistema do frontend web, F002 — criação e gestão de viagens (especificação m4, §5.2,
 * ST-WEB-F002-01 a 16). Cada teste cria as suas contas e viagens.
 */
import { randomUUID } from 'node:crypto';
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { pedirApiComSucesso } from '../utilitarios/api';
import { comMapasEmFalha, recuarPartida } from '../utilitarios/canal-de-teste';
import { notificacoesDe } from '../utilitarios/comunicacao';
import { Conta, criarContaConfirmada, idDe, tokenDe } from '../utilitarios/contas';
import {
  dataDaquiADias,
  dataEmPortugal,
  distancia,
  duracao,
  horaEmPortugal,
  instanteEmPortugal,
  partidaComoNaPagina,
} from '../utilitarios/datas';
import {
  aceitarConfirmacao,
  campoDaLista,
  esperarAlerta,
  esperarAlertaDaApi,
  esperarConfirmacao,
  esperarRespostaApi,
  esperarSemAlertas,
  iniciarSessao,
  pedidoNaLista,
} from '../utilitarios/pagina';
import {
  consultarViagem,
  criarViagem,
  criarViagemIndisponivel,
  indisponibilizar,
  passageiroAceite,
  pedirParticipacao,
  sufixoUnico,
  Viagem,
} from '../utilitarios/viagens';

/** Valores do formulário da viagem (`#origem`, `#destino`, `#data`, `#hora`, `#lugares`). */
interface CamposViagem {
  origem: string;
  destino: string;
  data: string;
  hora: string;
  lugares: string;
}

/** Valores válidos para criar uma viagem: locais com sufixo, T + 2 dias às 10:00, 3 lugares. */
function camposValidos(): CamposViagem {
  const sufixo = sufixoUnico();
  return {
    origem: `Porto ${sufixo}`,
    destino: `Braga ${sufixo}`,
    data: dataDaquiADias(2),
    hora: '10:00',
    lugares: '3',
  };
}

/** Preenche os campos indicados do formulário da viagem (os outros ficam como estão). */
async function preencherViagem(page: Page, campos: Partial<CamposViagem>): Promise<void> {
  for (const [campo, valor] of Object.entries(campos)) await page.locator(`#${campo}`).fill(valor);
}

/** Abre a gestão da viagem e espera pelo formulário de alteração. */
async function abrirGestao(page: Page, viagem: Viagem): Promise<void> {
  await page.goto(`/viagens/${viagem.id}/editar`);
  await expect(page.getByRole('heading', { name: 'Gerir viagem' })).toBeVisible();
  await expect(campoDaLista(page, 'Estado')).toBeVisible();
}

/** Número de viagens ativas da conta, lido pela API. */
async function totalDeViagensAtivas(conta: Conta): Promise<number> {
  const pagina = (await pedirApiComSucesso(
    'GET',
    '/viagens/minhas?pagina=1&tamanho=50',
    200,
    undefined,
    tokenDe(conta),
  )) as { total: number };
  return pagina.total;
}

/** Itens da lista «Viagens ativas» de `/viagens`. */
const itensDaLista = (page: Page) => page.locator('li.item-viagem');

test('ST-WEB-F002-01 — Criar viagem válida', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const campos = camposValidos();
  await iniciarSessao(page, condutor);

  await page.goto('/viagens/nova');
  await preencherViagem(page, campos);
  await page.getByRole('button', { name: 'Criar viagem' }).click();

  await expect(page).toHaveURL(/\/viagens$/);
  await expect(page.getByRole('status').filter({ hasText: /^\s*Viagem criada\./ })).toBeVisible();
  await expect(itensDaLista(page)).toHaveCount(1);
  const item = itensDaLista(page).first();
  await expect(item).toContainText(campos.origem);
  await expect(item).toContainText(campos.destino);
  await expect(item).toContainText('Ativa');
  await expect(item).toContainText('3 de 3 lugares disponíveis');
});

/** Casos de ST-WEB-F002-02 (e, em parte, de F002-15): campo com o erro, valores e mensagem. */
const casosViagemInvalida: {
  caso: string;
  campo: keyof CamposViagem;
  valores: (validos: CamposViagem) => Partial<CamposViagem>;
  mensagem: string;
}[] = [
  {
    caso: 'origem vazia',
    campo: 'origem',
    valores: () => ({ origem: '' }),
    mensagem: 'Indica a origem.',
  },
  {
    caso: 'origem com 201 caracteres',
    campo: 'origem',
    valores: () => ({ origem: 'o'.repeat(201) }),
    mensagem: 'A origem tem no máximo 200 caracteres.',
  },
  {
    caso: 'destino vazio',
    campo: 'destino',
    valores: () => ({ destino: '' }),
    mensagem: 'Indica o destino.',
  },
  {
    caso: 'destino com 201 caracteres',
    campo: 'destino',
    valores: () => ({ destino: 'd'.repeat(201) }),
    mensagem: 'O destino tem no máximo 200 caracteres.',
  },
  {
    caso: 'destino igual à origem, em maiúsculas',
    campo: 'destino',
    valores: (v) => ({ destino: v.origem.toUpperCase() }),
    mensagem: 'A origem e o destino não podem ser o mesmo local.',
  },
  {
    caso: 'data vazia',
    campo: 'data',
    valores: () => ({ data: '' }),
    mensagem: 'Indica a data da viagem.',
  },
  {
    caso: 'hora vazia',
    campo: 'hora',
    valores: () => ({ hora: '' }),
    mensagem: 'Indica a hora da viagem.',
  },
  {
    caso: 'data e hora passadas',
    campo: 'hora',
    valores: () => ({ data: dataDaquiADias(-1), hora: '10:00' }),
    mensagem: 'A data e a hora têm de ser posteriores ao momento atual.',
  },
  {
    caso: '0 lugares',
    campo: 'lugares',
    valores: () => ({ lugares: '0' }),
    mensagem: 'Indica pelo menos 1 lugar.',
  },
  {
    caso: '9 lugares',
    campo: 'lugares',
    valores: () => ({ lugares: '9' }),
    mensagem: 'O máximo é 8 lugares.',
  },
  {
    caso: 'lugares vazio',
    campo: 'lugares',
    valores: () => ({ lugares: '' }),
    mensagem: 'Indica o número de lugares.',
  },
  {
    caso: '1.5 lugares',
    campo: 'lugares',
    valores: () => ({ lugares: '1.5' }),
    mensagem: 'Indica um número inteiro de lugares.',
  },
];

for (const { caso, campo, valores, mensagem } of casosViagemInvalida) {
  test(`ST-WEB-F002-02 — Criar viagem com dados inválidos (${caso})`, async ({ page }) => {
    const condutor = await criarContaConfirmada('CD');
    const validos = camposValidos();
    await iniciarSessao(page, condutor);

    await page.goto('/viagens/nova');
    await preencherViagem(page, { ...validos, ...valores(validos) });
    await page.getByRole('button', { name: 'Criar viagem' }).click();

    await expect(page.locator(`#erro-${campo}`)).toHaveText(mensagem);
    await expect(page).toHaveURL(/\/viagens\/nova$/);
    expect(await totalDeViagensAtivas(condutor)).toBe(0);
  });
}

test('ST-WEB-F002-03 — Criar viagem com o serviço de mapas indisponível', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const campos = camposValidos();
  await iniciarSessao(page, condutor);

  await comMapasEmFalha(idDe(condutor), async () => {
    await page.goto('/viagens/nova');
    await preencherViagem(page, campos);
    const resposta = esperarRespostaApi(page, 'POST', /\/viagens$/);
    await page.getByRole('button', { name: 'Criar viagem' }).click();

    // Mapas em baixo (AUX-08): a API responde 502 com a mensagem informativa.
    await esperarAlertaDaApi(page, resposta, 502);
    await expect(page).toHaveURL(/\/viagens\/nova$/);
    for (const [nome, valor] of Object.entries(campos))
      await expect(page.locator(`#${nome}`)).toHaveValue(valor);
  });

  // Passo 3: AUX-08 desligado (no fim do bloco acima) e `/viagens`.
  await page.goto('/viagens');
  await expect(page.getByText('Ainda não tens viagens ativas.')).toBeVisible();
});

test('ST-WEB-F002-04 — Consultar as viagens ativas', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const passageiro = await criarContaConfirmada('PA');
  const livre = await criarViagem(condutor);
  const comPassageiro = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, comPassageiro);
  const indisponivel = await criarViagemIndisponivel(condutor);
  await iniciarSessao(page, condutor);

  await page.goto('/viagens');

  await expect(itensDaLista(page)).toHaveCount(2);
  await expect(itensDaLista(page).filter({ hasText: livre.origem })).toContainText(
    '3 de 3 lugares disponíveis',
  );
  await expect(itensDaLista(page).filter({ hasText: comPassageiro.origem })).toContainText(
    '2 de 3 lugares disponíveis',
  );
  await expect(page.getByText(indisponivel.origem)).toHaveCount(0);
});

test('ST-WEB-F002-05 — Sem viagens ativas', async ({ page }) => {
  const terceiro = await criarContaConfirmada('T3');
  await iniciarSessao(page, terceiro);

  await page.goto('/viagens');

  await expect(page.getByText('Ainda não tens viagens ativas.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Criar viagem', exact: true })).toBeVisible();
});

test('ST-WEB-F002-06 — Alterar viagem', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  const sufixo = sufixoUnico();
  const novos = {
    origem: `Lisboa ${sufixo}`,
    destino: `Coimbra ${sufixo}`,
    data: dataDaquiADias(3),
    hora: '11:30',
    lugares: '5',
  };
  await iniciarSessao(page, condutor);

  // Passo 1: em /viagens, «Gerir viagem».
  await page.goto('/viagens');
  await page
    .getByRole('link', { name: `Gerir viagem de ${viagem.origem} para ${viagem.destino}` })
    .click();

  // Passo 2: o formulário vem com os valores atuais.
  await expect(page.locator('#origem')).toHaveValue(viagem.origem);
  await expect(page.locator('#destino')).toHaveValue(viagem.destino);
  await expect(page.locator('#data')).toHaveValue(dataEmPortugal(viagem.partidaEm));
  await expect(page.locator('#hora')).toHaveValue(horaEmPortugal(viagem.partidaEm));
  await expect(page.locator('#lugares')).toHaveValue('3');

  // Passo 3: alterar e guardar.
  await preencherViagem(page, novos);
  await page.getByRole('button', { name: 'Guardar alterações' }).click();
  await esperarConfirmacao(page, 'Viagem atualizada.');

  // Passo 4: recarregar.
  await page.reload();
  await expect(campoDaLista(page, 'Percurso')).toContainText(novos.origem);
  await expect(campoDaLista(page, 'Percurso')).toContainText(novos.destino);
  const novaPartida = instanteEmPortugal(novos.data, novos.hora);
  await expect(campoDaLista(page, 'Partida')).toHaveText(partidaComoNaPagina(novaPartida));
  await expect(campoDaLista(page, 'Lugares disponíveis')).toHaveText('5 de 5');
});

test('ST-WEB-F002-07 — Alterar viagem com o serviço de mapas indisponível', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, condutor);

  // Passo 1: a página abre antes de os mapas falharem.
  await abrirGestao(page, viagem);
  await comMapasEmFalha(idDe(condutor), async () => {
    await page.locator('#origem').fill(`Lisboa ${viagem.sufixo}`);
    const resposta = esperarRespostaApi(page, 'PUT', new RegExp(`/viagens/${viagem.id}$`));
    await page.getByRole('button', { name: 'Guardar alterações' }).click();
    await esperarAlertaDaApi(page, resposta, 502);
  });

  // Passo 3: mapas de volta e recarregar.
  await page.reload();
  await expect(campoDaLista(page, 'Percurso')).toContainText(viagem.origem);
  await expect(page.locator('#origem')).toHaveValue(viagem.origem);
});

test('ST-WEB-F002-08 — Viagem que já partiu não é alterável', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  await recuarPartida(viagem.id); // V-PART
  await iniciarSessao(page, condutor);

  await page.goto(`/viagens/${viagem.id}/editar`);

  await expect(page.getByText('Esta viagem já não pode ser alterada.')).toBeVisible();
  await expect(page.locator('#origem')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Guardar alterações' })).toHaveCount(0);
});

test('ST-WEB-F002-09 — Oferecer menos lugares do que os ocupados', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  await passageiroAceite(condutor, await criarContaConfirmada('PA'), viagem);
  await passageiroAceite(condutor, await criarContaConfirmada('PB'), viagem, {
    recolha: `Trofa ${viagem.sufixo}`,
    destino: null,
  });
  await iniciarSessao(page, condutor);

  await abrirGestao(page, viagem);
  await page.locator('#lugares').fill('1');
  await page.getByRole('button', { name: 'Guardar alterações' }).click();

  await expect(page.locator('#erro-lugares')).toHaveText(
    'Já tens 2 lugares ocupados nesta viagem. Não podes oferecer menos.',
  );
  // A viagem não muda.
  const lida = await consultarViagem(condutor, viagem.id);
  expect(lida.lugaresOferecidos).toBe(3);
  expect(lida.lugaresDisponiveis).toBe(1);
  await page.reload();
  await expect(campoDaLista(page, 'Lugares disponíveis')).toHaveText('1 de 3');
});

test('ST-WEB-F002-10 — Indisponibilizar viagem', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, condutor);
  const zona = page.getByRole('region', { name: 'Indisponibilizar viagem' });

  await abrirGestao(page, viagem);
  await zona.getByRole('button', { name: 'Indisponibilizar' }).click();
  await zona.getByRole('button', { name: 'Não', exact: true }).click();
  await expect(campoDaLista(page, 'Estado')).toHaveText('Ativa');

  await zona.getByRole('button', { name: 'Indisponibilizar' }).click();
  await zona.getByRole('button', { name: 'Sim, indisponibilizar' }).click();
  await esperarConfirmacao(page, 'Viagem indisponibilizada.');
  await expect(campoDaLista(page, 'Estado')).toHaveText('Indisponibilizada');
  await expect(page.getByText('Esta viagem já não pode ser alterada.')).toBeVisible();
  // Nenhuma opção de eliminar.
  await expect(page.getByRole('button', { name: /eliminar|apagar/i })).toHaveCount(0);
  await expect(page.getByRole('link', { name: /eliminar|apagar/i })).toHaveCount(0);

  await page.goto('/viagens');
  await expect(page.getByText('Ainda não tens viagens ativas.')).toBeVisible();
  await expect(page.getByText(viagem.origem)).toHaveCount(0);
});

/** Casos de ST-WEB-F002-11: identificador no endereço e mensagem do alerta. */
const casosGestaoAlheia: { caso: string; id: (vFut: Viagem) => string; mensagem: string }[] = [
  {
    caso: 'A, viagem de outro condutor',
    id: (v) => v.id,
    mensagem: 'Só o condutor pode gerir esta viagem.',
  },
  { caso: 'B, UUID sem viagem', id: () => randomUUID(), mensagem: 'Viagem não encontrada.' },
  { caso: 'C, abc', id: () => 'abc', mensagem: 'Viagem não encontrada.' },
];

for (const { caso, id, mensagem } of casosGestaoAlheia) {
  test(`ST-WEB-F002-11 — Gerir viagem de outro condutor ou inexistente (caso ${caso})`, async ({
    page,
  }) => {
    const viagem = await criarViagem(await criarContaConfirmada('CD'));
    await iniciarSessao(page, await criarContaConfirmada('T3'));

    await page.goto(`/viagens/${id(viagem)}/editar`);

    await esperarAlerta(page, mensagem);
    await expect(page.getByRole('link', { name: 'Voltar às minhas viagens' })).toBeVisible();
    await expect(page.locator('form')).toHaveCount(0);
  });
}

test('ST-WEB-F002-12 — Viagem alterada noutra sessão', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, condutor);
  await abrirGestao(page, viagem);
  // A viagem é indisponibilizada pela API depois de a página abrir.
  await indisponibilizar(condutor, viagem);

  await page.locator('#origem').fill(`Lisboa ${viagem.sufixo}`);
  const resposta = esperarRespostaApi(page, 'PUT', new RegExp(`/viagens/${viagem.id}$`));
  await page.getByRole('button', { name: 'Guardar alterações' }).click();

  // A viagem já não está ativa: conflito (409).
  await esperarAlertaDaApi(page, resposta, 409);
  await expect(campoDaLista(page, 'Estado')).toHaveText('Indisponibilizada');
});

test('ST-WEB-F002-13 — Simular a alteração antes de guardar', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const passageiro = await criarContaConfirmada('PA');
  const viagem = await criarViagem(condutor);
  const recolha = `Maia ${viagem.sufixo}`;
  await passageiroAceite(condutor, passageiro, viagem, { recolha, destino: null });
  const antes = await consultarViagem(condutor, viagem.id);
  const avisosAntes = await alteracoesNotificadas(passageiro);
  const novoDestino = `Guimarães ${viagem.sufixo}`;
  await iniciarSessao(page, condutor);
  await abrirGestao(page, viagem);

  // Passos 1 e 2: mudar o destino e pedir a simulação («Ver nova rota»).
  await page.locator('#destino').fill(novoDestino);
  const respostaSimulacao = esperarRespostaApi(
    page,
    'POST',
    new RegExp(`/viagens/${viagem.id}/simular-alteracao$`),
  );
  await page.getByRole('button', { name: 'Ver nova rota' }).click();
  const simulada = (await (await respostaSimulacao).json()) as {
    distanciaTotalKm: number;
    duracaoTotalMinutos: number;
    estimativaCusto: { custoPorParticipante: number } | null;
  };
  const novaRota = page.getByRole('region', { name: 'Nova rota (por guardar)' });
  const resumo = novaRota.locator('p').first();
  await expect(resumo).toContainText(distancia(simulada.distanciaTotalKm));
  await expect(resumo).toContainText(`cerca de ${duracao(simulada.duracaoTotalMinutos)}`);
  await expect(resumo).toContainText('Custo indicativo por participante');
  expect(simulada.estimativaCusto).not.toBeNull();
  await expect(novaRota.locator('.leaflet-overlay-pane path')).toHaveCount(1);
  await expect(
    novaRota.locator(`.marcador-ponto[aria-label$="Recolha de passageiro: ${recolha}"]`),
  ).toHaveCount(1);
  await expect(novaRota.getByText(novoDestino)).not.toHaveCount(0);

  // Passo 3: sair sem guardar (a página pergunta, aceita-se sair) e abrir os detalhes da viagem.
  aceitarConfirmacao(page);
  await page.getByRole('link', { name: 'Voltar às minhas viagens' }).click();
  await expect(page).toHaveURL(/\/viagens$/);
  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.destino);
  await expect(page.getByRole('heading', { level: 1 })).not.toContainText(novoDestino);
  await expect(page.locator('.factos')).toContainText(distancia(antes.distanciaKm ?? 0));
  expect((await consultarViagem(condutor, viagem.id)).destino).toBe(viagem.destino);
  expect(await alteracoesNotificadas(passageiro)).toBe(avisosAntes);

  // Passo 4: voltar à gestão, o mesmo destino e guardar.
  await abrirGestao(page, viagem);
  await page.locator('#destino').fill(novoDestino);
  await page.getByRole('button', { name: 'Guardar alterações' }).click();
  await esperarConfirmacao(page, 'Viagem atualizada.');
  const depois = await consultarViagem(condutor, viagem.id);
  expect(depois.destino).toBe(novoDestino);
  expect(depois.distanciaKm).toBe(simulada.distanciaTotalKm);
  expect(depois.duracaoMinutos).toBe(simulada.duracaoTotalMinutos);
  expect(depois.estimativaCusto?.custoPorParticipante).toBe(
    simulada.estimativaCusto?.custoPorParticipante,
  );
  await expect(campoDaLista(page, 'Rota')).toHaveText(
    `${distancia(simulada.distanciaTotalKm)} · cerca de ${duracao(simulada.duracaoTotalMinutos)}`,
  );
});

test('ST-WEB-F002-14 — Alterar só a hora e os lugares sem o serviço de mapas', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const viagem = await criarViagem(condutor);
  const antes = await consultarViagem(condutor, viagem.id);
  const umaHoraDepois = new Date(Date.parse(viagem.partidaEm) + 60 * 60 * 1000).toISOString();
  await iniciarSessao(page, condutor);
  await abrirGestao(page, viagem);
  const rotaAntes = await campoDaLista(page, 'Rota').textContent();

  await comMapasEmFalha(idDe(condutor), async () => {
    await preencherViagem(page, {
      data: dataEmPortugal(umaHoraDepois),
      hora: horaEmPortugal(umaHoraDepois),
      lugares: '4',
    });
    await page.getByRole('button', { name: 'Guardar alterações' }).click();
    await esperarConfirmacao(page, 'Viagem atualizada.');
    await esperarSemAlertas(page);

    // Passo 3: recarregar.
    await page.reload();
    await expect(campoDaLista(page, 'Partida')).toHaveText(partidaComoNaPagina(umaHoraDepois));
    await expect(campoDaLista(page, 'Lugares disponíveis')).toHaveText('4 de 4');
    await expect(campoDaLista(page, 'Rota')).toHaveText(rotaAntes ?? '');
  });
  const depois = await consultarViagem(condutor, viagem.id);
  expect(depois.distanciaKm).toBe(antes.distanciaKm);
  expect(depois.duracaoMinutos).toBe(antes.duracaoMinutos);
});

/** Casos de ST-WEB-F002-15: campo do caso, valores e mensagem. */
const casosAlteracaoInvalida = casosViagemInvalida.filter(({ caso }) =>
  [
    'origem vazia',
    'destino igual à origem, em maiúsculas',
    'data e hora passadas',
    '9 lugares',
  ].includes(caso),
);

for (const { caso, campo, valores, mensagem } of casosAlteracaoInvalida) {
  test(`ST-WEB-F002-15 — Alterar viagem com dados inválidos (${caso})`, async ({ page }) => {
    const condutor = await criarContaConfirmada('CD');
    const viagem = await criarViagem(condutor);
    await iniciarSessao(page, condutor);
    await abrirGestao(page, viagem);
    const antes = {
      percurso: await campoDaLista(page, 'Percurso').textContent(),
      partida: await campoDaLista(page, 'Partida').textContent(),
      lugares: await campoDaLista(page, 'Lugares disponíveis').textContent(),
    };
    const atuais = { ...camposValidos(), origem: viagem.origem, destino: viagem.destino };

    await preencherViagem(page, valores(atuais));
    await page.getByRole('button', { name: 'Guardar alterações' }).click();

    await expect(page.locator(`#erro-${campo}`)).toHaveText(mensagem);
    await expect(page.locator(`#${campo}`)).toBeFocused();

    // Passo 3: recarregar; a viagem está como antes.
    await page.reload();
    await expect(campoDaLista(page, 'Percurso')).toHaveText(antes.percurso ?? '');
    await expect(campoDaLista(page, 'Partida')).toHaveText(antes.partida ?? '');
    await expect(campoDaLista(page, 'Lugares disponíveis')).toHaveText(antes.lugares ?? '');
  });
}

test('ST-WEB-F002-16 — Concluir viagem depois da partida', async ({ page, abrirOutraPagina }) => {
  const condutor = await criarContaConfirmada('CD');
  const passageiro = await criarContaConfirmada('PB');
  const futura = await criarViagem(condutor);
  const partida = await criarViagem(condutor);
  await pedirParticipacao(passageiro, partida); // pedido pendente de PB
  await recuarPartida(partida.id); // V-PART
  await iniciarSessao(page, condutor);
  const zona = page.getByRole('region', { name: 'Concluir viagem' });

  // Passo 1: na V-FUT não há «Concluir viagem».
  await abrirGestao(page, futura);
  await expect(page.getByRole('button', { name: 'Concluir viagem' })).toHaveCount(0);

  // Passo 2: na V-PART, «Concluir viagem» pergunta e põe o foco no «Não».
  await abrirGestao(page, partida);
  await zona.getByRole('button', { name: 'Concluir viagem' }).click();
  await expect(zona).toContainText('os pedidos pendentes são cancelados');
  await expect(zona.getByRole('button', { name: 'Não', exact: true })).toBeFocused();

  // Passo 3: «Não» devolve o foco a «Concluir viagem».
  await zona.getByRole('button', { name: 'Não', exact: true }).click();
  await expect(zona.getByRole('button', { name: 'Concluir viagem' })).toBeFocused();

  // Passo 4: concluir.
  await zona.getByRole('button', { name: 'Concluir viagem' }).click();
  await zona.getByRole('button', { name: 'Sim, concluir' }).click();
  await esperarConfirmacao(page, 'Viagem concluída.');
  await expect(campoDaLista(page, 'Estado')).toHaveText('Concluída');
  await expect(page.locator('form')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Concluir viagem' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Indisponibilizar' })).toHaveCount(0);

  // O pedido de PB fica «Cancelada» (especificação §2.5).
  const paginaPassageiro = await abrirOutraPagina();
  await iniciarSessao(paginaPassageiro, passageiro);
  await paginaPassageiro.goto('/participacoes');
  await expect(pedidoNaLista(paginaPassageiro, partida).locator('.estado')).toHaveText('Cancelada');
});

/** Número de notificações «Alteração da viagem» recebidas pela conta (pela API). */
async function alteracoesNotificadas(conta: Conta): Promise<number> {
  const notificacoes = await notificacoesDe(conta);
  return notificacoes.filter((n) => n.tipo === 'AlteracaoViagem').length;
}
