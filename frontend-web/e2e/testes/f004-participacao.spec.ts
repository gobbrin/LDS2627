/**
 * Testes de sistema do frontend web, F004 — pedido e gestão de participação (especificação m4,
 * §5.4, ST-WEB-F004-01 a 20). Cada teste cria as suas contas e viagens.
 *
 * Páginas: o detalhe da viagem (`/pesquisa/:id`), a participação numa viagem (`/participacoes/:id`:
 * o formulário do pedido para o passageiro, a gestão dos pedidos para o condutor) e «Os meus
 * pedidos» (`/participacoes`). Aceitar, rejeitar e cancelar pedem confirmação (`confirm`).
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { comMapasEmFalha, recuarPartida } from '../utilitarios/canal-de-teste';
import { distancia } from '../utilitarios/datas';
import { Conta, criarContaComNomeUnico, idDe } from '../utilitarios/contas';
import {
  aceitarConfirmacao,
  erroDaResposta,
  esperarAlerta,
  esperarAlertaDaApi,
  esperarConfirmacao,
  esperarPaginaPronta,
  esperarRespostaApi,
  iniciarSessao,
  pedidoNaLista,
  recusarConfirmacao,
} from '../utilitarios/pagina';
import {
  aceitarPedido,
  consultarViagem,
  criarViagem,
  criarViagemCheia,
  decidirPedido,
  indisponibilizar,
  passageiroAceite,
  pedidosDe,
  pedidosPendentes,
  pedirParticipacao,
  Viagem,
} from '../utilitarios/viagens';

/** Abre `/participacoes/:id` e espera pela viagem. */
async function abrirParticipacao(page: Page, viagem: Viagem): Promise<void> {
  await page.goto(`/participacoes/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 2 }).first()).toContainText(viagem.origem);
}

/** Preenche a recolha e o destino do pedido (texto vazio deixa o campo em branco). */
async function preencherPontos(page: Page, recolha: string, destino: string): Promise<void> {
  await page.locator('#recolha').fill(recolha);
  await page.locator('#destino-pedido').fill(destino);
}

/** Cartão de um pedido pendente na gestão do condutor, pelo nome de quem pediu. */
const cartaoPendente = (page: Page, nome: string) =>
  page.locator('article.card').filter({ hasText: nome });

/** Abre «Os meus pedidos» de outra conta, num contexto novo, e devolve a página. */
async function meusPedidosDe(abrirOutraPagina: () => Promise<Page>, quem: Conta) {
  const pagina = await abrirOutraPagina();
  await iniciarSessao(pagina, quem);
  await pagina.goto('/participacoes');
  return pagina;
}

test('ST-WEB-F004-01 — Pedir participação com recolha e destino', async ({ page }) => {
  const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
  await iniciarSessao(page, await criarContaComNomeUnico('PA'));

  await page.goto(`/pesquisa/${viagem.id}`);
  await page.getByRole('link', { name: 'Pedir participação', exact: true }).click();
  await preencherPontos(page, `Maia ${viagem.sufixo}`, `Famalicão ${viagem.sufixo}`);
  await page.getByRole('button', { name: 'Enviar pedido' }).click();
  await esperarConfirmacao(page, 'Pedido enviado. Aguarda a decisão do condutor.');

  await page.goto('/participacoes');
  await expect(pedidoNaLista(page, viagem).locator('.estado')).toHaveText('Pendente');
});

test('ST-WEB-F004-02 — Pedir participação só com um ponto (caso A, só recolha)', async ({
  page,
  abrirOutraPagina,
}) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(condutor);
  const recolha = `Maia ${viagem.sufixo}`;
  await iniciarSessao(page, passageiro);

  await abrirParticipacao(page, viagem);
  await preencherPontos(page, recolha, '');
  await page.getByRole('button', { name: 'Enviar pedido' }).click();
  await esperarConfirmacao(page, 'Pedido enviado. Aguarda a decisão do condutor.');
  await page.goto('/participacoes');
  await expect(pedidoNaLista(page, viagem).locator('.estado')).toHaveText('Pendente');

  // Passo 2: o condutor vê o pedido pendente; o destino é o da viagem.
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, condutor);
  await abrirParticipacao(paginaCondutor, viagem);
  await expect(cartaoPendente(paginaCondutor, passageiro.nome)).toContainText(
    `${recolha} → ${viagem.destino}`,
  );
});

test('ST-WEB-F004-02 — Pedir participação só com um ponto (caso B, só destino)', async ({
  page,
  abrirOutraPagina,
}) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PB');
  const viagem = await criarViagem(condutor);
  const destino = `Famalicão ${viagem.sufixo}`;
  await iniciarSessao(page, passageiro);

  await abrirParticipacao(page, viagem);
  await preencherPontos(page, '', destino);
  await page.getByRole('button', { name: 'Enviar pedido' }).click();
  await esperarConfirmacao(page, 'Pedido enviado. Aguarda a decisão do condutor.');
  await page.goto('/participacoes');
  await expect(pedidoNaLista(page, viagem).locator('.estado')).toHaveText('Pendente');

  // Passo 2: o condutor vê o pedido pendente; a recolha é a origem da viagem (P-20).
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, condutor);
  await abrirParticipacao(paginaCondutor, viagem);
  await expect(cartaoPendente(paginaCondutor, passageiro.nome)).toContainText(
    `${viagem.origem} → ${destino}`,
  );
});

test('ST-WEB-F004-03 — Pedir participação sem pontos', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, passageiro);
  await abrirParticipacao(page, viagem);
  const erro = page.locator('#erro-pontos');
  const simular = page.getByRole('button', { name: 'Simular impacto' });
  const enviar = page.getByRole('button', { name: 'Enviar pedido' });

  await expect(simular).toBeEnabled();
  await expect(enviar).toBeEnabled();
  for (const botao of [enviar, simular]) {
    await botao.click();
    await expect(erro).toHaveText('Indica pelo menos um ponto (recolha ou destino).');
    await expect(erro).not.toHaveAttribute('role', 'alert');
    await expect(page.locator('#recolha')).toBeFocused();
    await expect(simular).toBeEnabled();
    await expect(enviar).toBeEnabled();
  }
  expect(await pedidosDe(passageiro)).toEqual([]);
});

/** Casos de ST-WEB-F004-04: o que muda depois de o formulário abrir. */
const casosViagemSemPedidos: {
  caso: string;
  aplicar: (condutor: Conta, viagem: Viagem) => Promise<void>;
  mensagemFixa?: string;
}[] = [
  {
    caso: 'A, PA aceite, sem lugares',
    aplicar: async (condutor, viagem) => {
      await passageiroAceite(condutor, await criarContaComNomeUnico('PA'), viagem);
    },
    mensagemFixa: 'Não existem lugares disponíveis nesta viagem.',
  },
  {
    caso: 'B, viagem indisponibilizada',
    aplicar: (condutor, viagem) => indisponibilizar(condutor, viagem),
  },
  { caso: 'C, partida recuada', aplicar: (_, viagem) => recuarPartida(viagem.id) },
];

for (const { caso, aplicar, mensagemFixa } of casosViagemSemPedidos) {
  test(`ST-WEB-F004-04 — Pedir participação numa viagem que deixou de o permitir (caso ${caso})`, async ({
    page,
  }) => {
    const condutor = await criarContaComNomeUnico('CD');
    const passageiro = await criarContaComNomeUnico('PB');
    const viagem = await criarViagem(condutor, { lugares: 1 }); // V-UM
    await iniciarSessao(page, passageiro);
    await abrirParticipacao(page, viagem);
    await aplicar(condutor, viagem);

    await preencherPontos(page, `Trofa ${viagem.sufixo}`, '');
    const resposta = esperarRespostaApi(page, 'POST', /\/pedidos$/);
    await page.getByRole('button', { name: 'Enviar pedido' }).click();

    const recusa = await resposta;
    expect(recusa.status()).toBe(409);
    const mensagem = await erroDaResposta(recusa);
    // Em todos os casos o alerta é a mensagem da API (409, conflito), que diz o motivo; no caso A,
    // com o texto exato da especificação.
    if (mensagemFixa) expect(mensagem).toBe(mensagemFixa);
    await esperarAlerta(page, mensagem);
    expect(await pedidosDe(passageiro)).toEqual([]);
  });
}

/** Variante de ST-WEB-F004-04 (RC24-11): o detalhe diz o motivo a quem já teve um pedido. */
const casosMotivo: {
  caso: string;
  aplicar: (condutor: Conta, viagem: Viagem) => Promise<void>;
  motivo: string;
}[] = [
  {
    caso: 'já partiu',
    aplicar: (_, viagem) => recuarPartida(viagem.id),
    motivo: 'Esta viagem já não aceita pedidos: já partiu.',
  },
  {
    caso: 'sem lugares',
    aplicar: async (condutor, viagem) => {
      await passageiroAceite(condutor, await criarContaComNomeUnico('PA'), viagem);
    },
    motivo: 'Esta viagem não tem lugares disponíveis.',
  },
  {
    caso: 'não ativa',
    aplicar: (condutor, viagem) => indisponibilizar(condutor, viagem),
    motivo: 'Esta viagem já não aceita pedidos: não está ativa.',
  },
];

for (const { caso, aplicar, motivo } of casosMotivo) {
  test(`ST-WEB-F004-04 — Pedir participação numa viagem que deixou de o permitir (variante, ${caso})`, async ({
    page,
  }) => {
    const condutor = await criarContaComNomeUnico('CD');
    const passageiro = await criarContaComNomeUnico('PB');
    const viagem = await criarViagem(condutor, { lugares: 1 });
    // PB teve um pedido, que cancelou: continua a poder consultar a viagem.
    await decidirPedido(passageiro, await pedirParticipacao(passageiro, viagem), 'cancelar');
    await aplicar(condutor, viagem);
    await iniciarSessao(page, passageiro);

    await page.goto(`/pesquisa/${viagem.id}`);

    await expect(page.getByText(motivo, { exact: true })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Pedir participação', exact: true })).toHaveCount(
      0,
    );
  });
}

test('ST-WEB-F004-05 — O condutor não pode pedir na própria viagem', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, condutor);

  await page.goto(`/pesquisa/${viagem.id}`);

  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.getByRole('link', { name: 'Pedir participação', exact: true })).toHaveCount(0);
  await expect(page.getByRole('link', { name: 'Gerir pedidos e passageiros' })).toBeVisible();
});

/** Casos de ST-WEB-F004-06: pontos iguais aos da viagem. */
const casosPontosInvalidos: { caso: string; pontos: (v: Viagem) => [string, string] }[] = [
  { caso: 'A, recolha igual ao destino da viagem', pontos: (v) => [v.destino, ''] },
  { caso: 'B, destino igual à origem da viagem', pontos: (v) => ['', v.origem] },
];

for (const { caso, pontos } of casosPontosInvalidos) {
  test(`ST-WEB-F004-06 — Pontos não permitidos (caso ${caso})`, async ({ page }) => {
    const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
    const passageiro = await criarContaComNomeUnico('PA');
    await iniciarSessao(page, passageiro);
    await abrirParticipacao(page, viagem);

    await preencherPontos(page, ...pontos(viagem));
    const resposta = esperarRespostaApi(page, 'POST', /\/pedidos$/);
    await page.getByRole('button', { name: 'Enviar pedido' }).click();

    const recebida = await resposta;
    expect([400, 422]).toContain(recebida.status());
    await esperarAlerta(page, await erroDaResposta(recebida));
    expect(await pedidosDe(passageiro)).toEqual([]);
  });
}

test('ST-WEB-F004-07 — Pedir participação com o serviço de mapas indisponível', async ({
  page,
}) => {
  const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
  const passageiro = await criarContaComNomeUnico('PA');
  const recolha = `Maia ${viagem.sufixo}`;
  const destino = `Famalicão ${viagem.sufixo}`;
  await iniciarSessao(page, passageiro);
  await abrirParticipacao(page, viagem);

  await comMapasEmFalha(idDe(passageiro), async () => {
    await preencherPontos(page, recolha, destino);
    const resposta = esperarRespostaApi(page, 'POST', /\/pedidos$/);
    await page.getByRole('button', { name: 'Enviar pedido' }).click();
    await esperarAlertaDaApi(page, resposta, 502);
  });

  expect(await pedidosDe(passageiro)).toEqual([]);
  await expect(page.locator('#recolha')).toHaveValue(recolha);
  await expect(page.locator('#destino-pedido')).toHaveValue(destino);
});

test('ST-WEB-F004-08 — Consultar os pedidos pendentes de uma viagem', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const [pa, pb, t3] = [
    await criarContaComNomeUnico('PA'),
    await criarContaComNomeUnico('PB'),
    await criarContaComNomeUnico('T3'),
  ];
  const v1 = await criarViagem(condutor);
  const v2 = await criarViagem(condutor);
  await pedirParticipacao(pa, v1);
  await pedirParticipacao(pb, v1, { recolha: `Trofa ${v1.sufixo}`, destino: null });
  await pedirParticipacao(t3, v2);
  await iniciarSessao(page, condutor);

  await abrirParticipacao(page, v1);

  await expect(page.locator('article.card')).toHaveCount(2);
  await expect(cartaoPendente(page, pa.nome)).toHaveCount(1);
  await expect(cartaoPendente(page, pb.nome)).toHaveCount(1);
  await expect(page.getByText(t3.nome)).toHaveCount(0);
});

/** Viagem com um pedido pendente de PA (recolha «Maia <sufixo>»). */
async function viagemComPedidoPendente() {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(condutor);
  const participacaoId = await pedirParticipacao(passageiro, viagem);
  return { condutor, passageiro, viagem, participacaoId, recolha: `Maia ${viagem.sufixo}` };
}

test('ST-WEB-F004-09 — Simulação antes da decisão', async ({ page }) => {
  const { condutor, passageiro, viagem, recolha } = await viagemComPedidoPendente();
  const antes = await consultarViagem(condutor, viagem.id);
  await iniciarSessao(page, condutor);
  await abrirParticipacao(page, viagem);

  const resposta = esperarRespostaApi(page, 'POST', new RegExp(`/viagens/${viagem.id}/simulacao$`));
  await page.getByRole('button', { name: `Simular rota: pedido de ${passageiro.nome}` }).click();
  const simulacao = (await (await resposta).json()) as {
    distanciaSimuladaKm: number;
    duracaoSimuladaMinutos: number;
  };

  // Passo 2: o percurso e a duração com a participação, e a rota simulada no mapa.
  const km = distancia(simulacao.distanciaSimuladaKm);
  const minutos = Math.round(simulacao.duracaoSimuladaMinutos);
  await expect(page.getByText(`Com o pedido: ${km}, ${minutos} min.`)).toBeVisible();
  await expect(page.getByText(/^\s*Ordem com o pedido:/)).toContainText(recolha);
  await expect(page.locator('.leaflet-overlay-pane path')).toHaveCount(1);
  await expect(
    page.locator(`.marcador-ponto[aria-label$="Recolha de passageiro: ${recolha}"]`),
  ).toHaveCount(1);

  // Passo 3: os dados da viagem e os lugares não mudaram.
  await page.getByRole('link', { name: 'Voltar à viagem' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.locator('.detalhe-cabeca')).toContainText('3 lugares disponíveis');
  await expect(page.locator('.detalhe-cabeca')).toContainText('0 pontos adicionais');
  const depois = await consultarViagem(condutor, viagem.id);
  expect(depois).toEqual(antes);
  expect(await pedidosPendentes(condutor, viagem.id)).toHaveLength(1);
});

test('ST-WEB-F004-10 — Simulação com o serviço de mapas indisponível', async ({
  page,
  abrirOutraPagina,
}) => {
  const { condutor, passageiro, viagem } = await viagemComPedidoPendente();
  await iniciarSessao(page, condutor);
  await abrirParticipacao(page, viagem);
  const cartao = cartaoPendente(page, passageiro.nome);

  await comMapasEmFalha(idDe(condutor), async () => {
    // Passo 1: a simulação não está disponível.
    await page.getByRole('button', { name: `Simular rota: pedido de ${passageiro.nome}` }).click();
    await esperarConfirmacao(page, 'Não foi possível simular; podes decidir na mesma.');

    // Passo 2: a aceitação é recusada e o pedido continua pendente.
    const resposta = esperarRespostaApi(page, 'POST', /\/participacoes\/[^/]+\/aceitar$/);
    aceitarConfirmacao(page);
    await page
      .getByRole('button', { name: `Aceitar após simulação: pedido de ${passageiro.nome}` })
      .click();
    await esperarAlertaDaApi(page, resposta, 503);
    await expect(cartao).toHaveCount(1);
    expect(await pedidosPendentes(condutor, viagem.id)).toHaveLength(1);

    // Passo 3: rejeitar.
    aceitarConfirmacao(page);
    await page.getByRole('button', { name: `Rejeitar o pedido de ${passageiro.nome}` }).click();
    await expect(cartao).toHaveCount(0);
  });

  const paginaPassageiro = await meusPedidosDe(abrirOutraPagina, passageiro);
  await expect(pedidoNaLista(paginaPassageiro, viagem).locator('.estado')).toHaveText('Rejeitada');
});

/** Casos de ST-WEB-F004-11: partida futura ou recuada (com a viagem ainda ativa). */
const casosAceitar = [
  { caso: 'A, partida futura', recuar: false },
  { caso: 'B, partida recuada', recuar: true },
];

for (const { caso, recuar } of casosAceitar) {
  test(`ST-WEB-F004-11 — Aceitar pedido (caso ${caso})`, async ({ page, abrirOutraPagina }) => {
    const { condutor, passageiro, viagem } = await viagemComPedidoPendente();
    if (recuar) await recuarPartida(viagem.id);
    await iniciarSessao(page, condutor);
    await abrirParticipacao(page, viagem);

    await page.getByRole('button', { name: `Simular rota: pedido de ${passageiro.nome}` }).click();
    const aceitar = page.getByRole('button', {
      name: `Aceitar após simulação: pedido de ${passageiro.nome}`,
    });
    await expect(aceitar).toBeEnabled();
    aceitarConfirmacao(page);
    await aceitar.click();

    await expect(cartaoPendente(page, passageiro.nome)).toHaveCount(0);
    await expect(page.getByText('Não existem pedidos pendentes.')).toBeVisible();

    // Passo 3: `/viagens`.
    await page.goto('/viagens');
    await expect(pedidoNaLista(page, viagem)).toContainText('2 de 3 lugares disponíveis');
    const paginaPassageiro = await meusPedidosDe(abrirOutraPagina, passageiro);
    await expect(pedidoNaLista(paginaPassageiro, viagem).locator('.estado')).toHaveText('Aceite');
  });
}

test('ST-WEB-F004-12 — Aceitar sem lugares disponíveis', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const [pa, pb] = [await criarContaComNomeUnico('PA'), await criarContaComNomeUnico('PB')];
  const viagem = await criarViagem(condutor, { lugares: 1 }); // V-UM
  const pedidoPa = await pedirParticipacao(pa, viagem);
  await pedirParticipacao(pb, viagem, { recolha: `Trofa ${viagem.sufixo}`, destino: null });
  await iniciarSessao(page, condutor);
  await abrirParticipacao(page, viagem);
  await expect(page.locator('article.card')).toHaveCount(2);

  // O condutor simula o pedido de PB enquanto ainda há o lugar: «Aceitar após simulação» fica ativo.
  await page.getByRole('button', { name: `Simular rota: pedido de ${pb.nome}` }).click();
  const aceitar = page.getByRole('button', {
    name: `Aceitar após simulação: pedido de ${pb.nome}`,
  });
  await expect(aceitar).toBeEnabled();

  // PA é aceite pela API (por exemplo, noutra sessão): o único lugar fica ocupado.
  await aceitarPedido(condutor, pedidoPa);

  // Aceitar o pedido de PB: a API recusa com 409 e o alerta mostra a sua mensagem.
  const resposta = esperarRespostaApi(page, 'POST', /\/participacoes\/[^/]+\/aceitar$/);
  aceitarConfirmacao(page);
  await aceitar.click();
  await esperarAlertaDaApi(page, resposta, 409);

  // O pedido de PB continua pendente e pode ser rejeitado.
  await expect(cartaoPendente(page, pb.nome)).toHaveCount(1);
  expect((await pedidosPendentes(condutor, viagem.id)).map((p) => p.passageiroId)).toEqual([
    idDe(pb),
  ]);
  aceitarConfirmacao(page);
  await page.getByRole('button', { name: `Rejeitar o pedido de ${pb.nome}` }).click();
  await expect(cartaoPendente(page, pb.nome)).toHaveCount(0);
});

test('ST-WEB-F004-13 — Rejeitar pedido', async ({ page, abrirOutraPagina }) => {
  const { condutor, passageiro, viagem } = await viagemComPedidoPendente();
  await iniciarSessao(page, condutor);
  await abrirParticipacao(page, viagem);

  aceitarConfirmacao(page);
  await page.getByRole('button', { name: `Rejeitar o pedido de ${passageiro.nome}` }).click();
  await expect(cartaoPendente(page, passageiro.nome)).toHaveCount(0);
  const paginaPassageiro = await meusPedidosDe(abrirOutraPagina, passageiro);
  await expect(pedidoNaLista(paginaPassageiro, viagem).locator('.estado')).toHaveText('Rejeitada');

  await page.goto('/viagens');
  await expect(pedidoNaLista(page, viagem)).toContainText('3 de 3 lugares disponíveis');
});

test('ST-WEB-F004-14 — Consultar os próprios pedidos', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const pendente = await criarViagem(condutor);
  await pedirParticipacao(passageiro, pendente);
  const aceite = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, aceite);
  const rejeitada = await criarViagem(condutor);
  await decidirPedido(condutor, await pedirParticipacao(passageiro, rejeitada), 'rejeitar');
  const cancelada = await criarViagem(condutor);
  await decidirPedido(passageiro, await pedirParticipacao(passageiro, cancelada), 'cancelar');
  await iniciarSessao(page, passageiro);

  await page.goto('/participacoes');

  await expect(page.locator('li.item-viagem')).toHaveCount(4);
  for (const [viagem, estado] of [
    [pendente, 'Pendente'],
    [aceite, 'Aceite'],
    [rejeitada, 'Rejeitada'],
    [cancelada, 'Cancelada'],
  ] as const)
    await expect(pedidoNaLista(page, viagem).locator('.estado')).toHaveText(estado);
});

test('ST-WEB-F004-15 — Cancelar pedido pendente', async ({ page }) => {
  const { passageiro, viagem } = await viagemComPedidoPendente();
  await iniciarSessao(page, passageiro);
  await page.goto('/participacoes');
  const pedido = pedidoNaLista(page, viagem);
  const cancelar = pedido.getByRole('button', { name: /^Cancelar pedido/ });

  // Passos 1 e 2: pedir o cancelamento e não confirmar.
  recusarConfirmacao(page);
  await cancelar.click();
  await expect(pedido.locator('.estado')).toHaveText('Pendente');

  // Passo 3: pedir de novo e confirmar.
  aceitarConfirmacao(page);
  await cancelar.click();
  await esperarConfirmacao(page, 'Pedido cancelado.');
  await expect(pedido.locator('.estado')).toHaveText('Cancelada');
});

test('ST-WEB-F004-16 — Cancelar participação aceite antes da partida', async ({
  page,
  abrirOutraPagina,
}) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, viagem);
  await iniciarSessao(page, passageiro);
  await page.goto('/participacoes');
  const pedido = pedidoNaLista(page, viagem);

  aceitarConfirmacao(page);
  await pedido.getByRole('button', { name: /^Cancelar pedido/ }).click();
  await expect(pedido.locator('.estado')).toHaveText('Cancelada');

  // Passo 2: com a sessão do condutor, `/viagens`.
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, condutor);
  await paginaCondutor.goto('/viagens');
  await expect(pedidoNaLista(paginaCondutor, viagem)).toContainText('3 de 3 lugares disponíveis');
});

test('ST-WEB-F004-17 — Cancelar participação aceite depois da partida', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const passageiro = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, viagem);
  // Para a variante: outro pedido de PA, pendente, também numa viagem que já partiu.
  const outra = await criarViagem(condutor);
  await pedirParticipacao(passageiro, outra);
  await recuarPartida(outra.id);
  await iniciarSessao(page, passageiro);
  await page.goto('/participacoes');
  const pedido = pedidoNaLista(page, viagem);
  await expect(pedido.locator('.estado')).toHaveText('Aceite');
  // AUX-06 depois de a página dos pedidos abrir.
  await recuarPartida(viagem.id);

  aceitarConfirmacao(page);
  await pedido.getByRole('button', { name: /^Cancelar pedido/ }).click();
  await esperarAlerta(page, 'A participação aceite só pode ser cancelada até à hora de partida.');
  await expect(pedido.locator('.estado')).toHaveText('Aceite');

  // Variante: com a página aberta depois da partida, o aceite não oferece «Cancelar pedido»; o
  // pendente continua a oferecer.
  await page.reload();
  await expect(pedido.locator('.estado')).toHaveText('Aceite');
  await expect(pedido.getByRole('button', { name: /^Cancelar pedido/ })).toHaveCount(0);
  await expect(
    pedidoNaLista(page, outra).getByRole('button', { name: /^Cancelar pedido/ }),
  ).toHaveCount(1);
  // O mesmo no detalhe da viagem.
  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByText('O teu pedido nesta viagem está aceite.')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Cancelar o pedido nesta viagem' })).toHaveCount(0);
});

test('ST-WEB-F004-18 — Pedidos de viagem alheia', async ({ page }) => {
  const { passageiro, viagem } = await viagemComPedidoPendente();
  await iniciarSessao(page, await criarContaComNomeUnico('T3'));

  // O endereço direto dos pedidos da viagem é o da participação na viagem.
  await page.goto(`/participacoes/${viagem.id}`);
  await expect(page.getByRole('heading', { name: 'Participação na viagem' })).toBeVisible();

  // Sem gestão de pedidos: o formulário que qualquer utilizador sem pedido vê.
  await expect(page.locator('#recolha')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Pedidos pendentes' })).toHaveCount(0);
  await expect(page.locator('body')).not.toContainText(passageiro.nome);
});

test('ST-WEB-F004-19 — Simular o pedido antes de enviar', async ({ page, abrirOutraPagina }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(condutor);
  const recolhaPb = `Trofa ${viagem.sufixo}`;
  await passageiroAceite(condutor, await criarContaComNomeUnico('PB'), viagem, {
    recolha: recolhaPb,
    destino: null,
  });
  const passageiro = await criarContaComNomeUnico('PA');
  const recolha = `Maia ${viagem.sufixo}`;
  const lugaresAntes = (await consultarViagem(condutor, viagem.id)).lugaresDisponiveis;
  await iniciarSessao(page, passageiro);

  // Passos 1 a 3: detalhes, pedido de participação com a recolha e simular.
  await page.goto(`/pesquisa/${viagem.id}`);
  await page.getByRole('link', { name: 'Pedir participação', exact: true }).click();
  await page.locator('#recolha').fill(recolha);
  const resposta = esperarRespostaApi(
    page,
    'POST',
    new RegExp(`/viagens/${viagem.id}/simular-pedido$`),
  );
  await page.getByRole('button', { name: 'Simular impacto' }).click();
  const impacto = (await (await resposta).json()) as Record<string, number>;
  const minutos = (valor: number) => `${Math.round(valor)} min`;
  await expect(page.getByText(/^\s*Atual:/)).toHaveText(
    `Atual: ${distancia(impacto['distanciaOriginalKm'])}, ${minutos(impacto['duracaoOriginalMinutos'])}. ` +
      `Com o pedido: ${distancia(impacto['distanciaSimuladaKm'])}, ${minutos(impacto['duracaoSimuladaMinutos'])}. ` +
      `Diferença: ${distancia(impacto['desvioDistanciaKm'])}, ${minutos(impacto['desvioDuracaoMinutos'])}.`,
  );
  // O mapa com a origem, a recolha de PA e o destino; nada da recolha de PB.
  await expect(
    page.locator(`.marcador-ponto[aria-label$="Partida: ${viagem.origem}"]`),
  ).toHaveCount(1);
  await expect(
    page.locator(`.marcador-ponto[aria-label$="Recolha de passageiro: ${recolha}"]`),
  ).toHaveCount(1);
  await expect(
    page.locator(`.marcador-ponto[aria-label$="Destino: ${viagem.destino}"]`),
  ).toHaveCount(1);
  await expect(page.locator(`.marcador-ponto[aria-label*="${recolhaPb}"]`)).toHaveCount(0);
  await expect(page.locator('body')).not.toContainText(recolhaPb);

  // Passo 4: sair sem enviar; «Os meus pedidos» vazio.
  await page.goto('/participacoes');
  await expect(page.getByText('Não existem pedidos.')).toBeVisible();
  await expect(page.locator('li.item-viagem')).toHaveCount(0);

  // Passo 5: o condutor não tem pedidos pendentes e os lugares não mudaram.
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, condutor);
  await abrirParticipacao(paginaCondutor, viagem);
  await expect(paginaCondutor.getByText('Não existem pedidos pendentes.')).toBeVisible();
  await expect(paginaCondutor.getByText(`${lugaresAntes} lugares disponíveis`)).toBeVisible();
  expect((await consultarViagem(condutor, viagem.id)).lugaresDisponiveis).toBe(lugaresAntes);
});

test('ST-WEB-F004-20 — Simulação do pedido recusada (caso A, pedido pendente)', async ({
  page,
}) => {
  const { passageiro, viagem, participacaoId } = await viagemComPedidoPendente();
  await iniciarSessao(page, passageiro);

  await page.goto(`/pesquisa/${viagem.id}`);
  await abrirParticipacao(page, viagem);
  // Com o pedido pendente não há formulário nem simulação: só o estado e o cancelamento.
  await expect(page.getByText('Já tens um pedido pendente nesta viagem.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Cancelar pedido' })).toBeVisible();
  await expect(page.locator('#recolha')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Simular impacto' })).toHaveCount(0);
  expect((await pedidosDe(passageiro)).map((p) => p.id)).toEqual([participacaoId]);
});

test('ST-WEB-F004-20 — Simulação do pedido recusada (caso B, viagem cheia)', async ({ page }) => {
  const viagem = await criarViagemCheia(
    await criarContaComNomeUnico('CD'),
    await criarContaComNomeUnico('PA'),
  );
  const passageiro = await criarContaComNomeUnico('PB');
  await iniciarSessao(page, passageiro);

  // A ação não é oferecida, nem no detalhe nem na página da participação. Uma viagem cheia não se
  // mostra a quem não tem pedido nela: a página diz que não a encontrou, sem formulário.
  await page.goto(`/pesquisa/${viagem.id}`);
  await esperarPaginaPronta(page);
  await expect(page.getByRole('link', { name: 'Pedir participação', exact: true })).toHaveCount(0);
  await page.goto(`/participacoes/${viagem.id}`);
  // O `h1` desta página aparece logo; espera-se pelo alerta de que a viagem não foi encontrada.
  await expect(page.getByRole('alert').filter({ hasText: /\S/ })).toBeVisible();
  await expect(page.locator('#recolha')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Simular impacto' })).toHaveCount(0);
  expect(await pedidosDe(passageiro)).toEqual([]);
});

test('ST-WEB-F004-20 — Simulação do pedido recusada (caso C, mapas indisponíveis)', async ({
  page,
}) => {
  const viagem = await criarViagem(await criarContaComNomeUnico('CD'));
  const passageiro = await criarContaComNomeUnico('PA');
  const recolha = `Maia ${viagem.sufixo}`;
  await iniciarSessao(page, passageiro);
  await page.goto(`/pesquisa/${viagem.id}`);
  await page.getByRole('link', { name: 'Pedir participação', exact: true }).click();

  await comMapasEmFalha(idDe(passageiro), async () => {
    await page.locator('#recolha').fill(recolha);
    const resposta = esperarRespostaApi(
      page,
      'POST',
      new RegExp(`/viagens/${viagem.id}/simular-pedido$`),
    );
    await page.getByRole('button', { name: 'Simular impacto' }).click();
    await esperarAlertaDaApi(page, resposta, 502);
  });

  await expect(page.locator('#recolha')).toHaveValue(recolha);
  expect(await pedidosDe(passageiro)).toEqual([]);
});

test('ST-WEB-F004-20 — Simulação do pedido recusada (caso D, condutor)', async ({ page }) => {
  const condutor = await criarContaComNomeUnico('CD');
  const viagem = await criarViagem(condutor);
  await iniciarSessao(page, condutor);

  await page.goto(`/pesquisa/${viagem.id}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(viagem.origem);
  await expect(page.getByRole('button', { name: 'Simular impacto' })).toHaveCount(0);
  await expect(page.getByRole('link', { name: 'Pedir participação', exact: true })).toHaveCount(0);
  await abrirParticipacao(page, viagem);
  await expect(page.getByRole('heading', { name: 'Pedidos pendentes' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Simular impacto' })).toHaveCount(0);
  expect(await pedidosPendentes(condutor, viagem.id)).toEqual([]);
});
