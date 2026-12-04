/**
 * Testes de sistema do frontend web, cenários transversais (especificação m4, §5.10, ST-WEB-TR-01 a
 * 06): ecrã sem deslocamento horizontal, textos em português, conteúdo dos utilizadores como texto,
 * datas em hora de Portugal, servidor inacessível e tempo real sem o token no endereço.
 */
import { randomUUID } from 'node:crypto';
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { enviarMensagem, publicarAviso } from '../utilitarios/comunicacao';
import { Conta, criarContaComNomeUnico, criarContaConfirmada, idDe } from '../utilitarios/contas';
import {
  abrirComTempoReal,
  esperarAlerta,
  esperarPaginaPronta,
  iniciarSessao,
  preencherEntrada,
  tokenDaSessao,
} from '../utilitarios/pagina';
import {
  criarViagem,
  passageiroAceite,
  pedirParticipacao,
  sufixoUnico,
  Viagem,
} from '../utilitarios/viagens';

/** Mensagem do cliente quando a API não responde (rede em baixo). */
const SEM_SERVIDOR = 'Não foi possível contactar o servidor. Verifica a ligação e tenta novamente.';

/** Rotas sem sessão (o `visitanteGuard` manda quem tem sessão para `/inicio`). */
const ROTAS_DE_VISITANTE = [
  '/',
  '/entrar',
  '/registo',
  '/reenviar-confirmacao',
  '/confirmar-conta?token=ligacao-invalida',
  '/caminho-que-nao-existe',
];

/** Dados para as rotas autenticadas terem conteúdo: viagens, pedidos, avisos e mensagens. */
interface DadosDasRotas {
  utilizador: Conta;
  outro: Conta;
  viagemPropria: Viagem;
  viagemAlheia: Viagem;
}

/**
 * Prepara `utilizador` (T3) com dados em todas as rotas: uma viagem própria com um passageiro
 * aceite, uma participação aceite na viagem de outro condutor (com um aviso) e uma conversa.
 */
async function prepararDadosDasRotas(): Promise<DadosDasRotas> {
  const utilizador = await criarContaComNomeUnico('T3');
  const outro = await criarContaComNomeUnico('CD');
  const viagemPropria = await criarViagem(utilizador);
  await passageiroAceite(utilizador, await criarContaComNomeUnico('PA'), viagemPropria);
  const viagemAlheia = await criarViagem(outro);
  await passageiroAceite(outro, utilizador, viagemAlheia);
  await publicarAviso(outro, viagemAlheia, 'Aviso para as rotas.');
  await enviarMensagem(outro, utilizador, 'Mensagem para as rotas.');
  await enviarMensagem(utilizador, outro, 'Resposta para as rotas.');
  return { utilizador, outro, viagemPropria, viagemAlheia };
}

/** Rotas autenticadas, com os identificadores dos dados preparados. */
function rotasAutenticadas(dados: DadosDasRotas): string[] {
  return [
    '/inicio',
    '/perfil',
    '/viagens',
    '/viagens/nova',
    `/viagens/${dados.viagemPropria.id}/editar`,
    '/pesquisa',
    `/pesquisa/${dados.viagemAlheia.id}`,
    '/participacoes',
    `/participacoes/${dados.viagemPropria.id}`,
    `/mensagens?destinatario=${idDe(dados.outro)}`,
    '/notificacoes',
    '/historico',
    `/avisos/${dados.viagemAlheia.id}`,
    `/utilizadores/${idDe(dados.outro)}`,
  ];
}

/** Abre a rota e devolve-a se a página tiver deslocamento horizontal (scrollWidth > clientWidth). */
async function deslocamentoHorizontal(page: Page, rota: string): Promise<string | null> {
  await page.goto(rota);
  await esperarPaginaPronta(page);
  const { largura, visivel } = await page.evaluate(() => ({
    largura: document.documentElement.scrollWidth,
    visivel: document.documentElement.clientWidth,
  }));
  return largura <= visivel ? null : `${rota} (${largura} > ${visivel})`;
}

for (const largura of [360, 768, 1280, 1920]) {
  test(`ST-WEB-TR-01 — Sem deslocamento horizontal (${largura} px)`, async ({ page }) => {
    const dados = await prepararDadosDasRotas();
    await page.setViewportSize({ width: largura, height: 900 });
    const comDeslocamento: string[] = [];

    for (const rota of ROTAS_DE_VISITANTE) {
      const problema = await deslocamentoHorizontal(page, rota);
      if (problema) comDeslocamento.push(problema);
    }
    await iniciarSessao(page, dados.utilizador);
    for (const rota of rotasAutenticadas(dados)) {
      const problema = await deslocamentoHorizontal(page, rota);
      if (problema) comDeslocamento.push(problema);
    }

    expect(comDeslocamento).toEqual([]);
  });
}

/** Textos genéricos em inglês que não podem aparecer (palavras inteiras). */
const TEXTOS_EM_INGLES = /\b(Error|Not Found|Unauthorized|Submit|Loading)\b/;

/** Uma rota e, se houver, o estado de erro a provocar nela depois de abrir. */
interface RotaComErro {
  rota: string;
  provocarErro?: (page: Page) => Promise<void>;
}

/** Prime o botão e espera por um erro no ecrã (alerta com texto ou erro de campo). */
async function premirEsperarErro(page: Page, botao: string): Promise<void> {
  await page.getByRole('button', { name: botao, exact: true }).click();
  const erro = page.getByRole('alert').filter({ hasText: /\S/ }).or(page.locator('.field-error'));
  await expect(erro.first()).toBeVisible();
}

test('ST-WEB-TR-02 — Textos em português europeu', async ({ page, context }) => {
  const dados = await prepararDadosDasRotas();
  const inexistente = randomUUID();
  const deVisitante: RotaComErro[] = [
    { rota: '/' },
    {
      rota: '/entrar',
      provocarErro: async (p) => {
        await preencherEntrada(p, `ninguem-${sufixoUnico()}@estg.ipp.pt`, 'Errada-123');
        await esperarAlerta(p, 'Credenciais inválidas.');
      },
    },
    { rota: '/registo', provocarErro: (p) => premirEsperarErro(p, 'Criar conta') },
    {
      rota: '/reenviar-confirmacao',
      provocarErro: (p) => premirEsperarErro(p, 'Enviar nova ligação'),
    },
    { rota: '/confirmar-conta?token=ligacao-invalida' },
    { rota: '/caminho-que-nao-existe' },
  ];
  const autenticadas: RotaComErro[] = [
    ...rotasAutenticadas(dados).map((rota) => ({ rota })),
    { rota: '/viagens/nova', provocarErro: (p) => premirEsperarErro(p, 'Criar viagem') },
    { rota: `/pesquisa/${inexistente}` },
    { rota: `/participacoes/${inexistente}` },
    { rota: `/viagens/${inexistente}/editar` },
    { rota: `/avisos/${inexistente}` },
    { rota: `/utilizadores/${inexistente}` },
    { rota: `/mensagens?destinatario=${inexistente}` },
    {
      rota: '/historico',
      provocarErro: async (p) => {
        await context.setOffline(true);
        await premirEsperarErro(p, 'Atualizar histórico');
        await context.setOffline(false);
      },
    },
  ];
  const encontrados: string[] = [];

  // Passo 1: percorrer as rotas (com e sem sessão) e guardar o texto visível.
  const percorrer = async (rotas: RotaComErro[]) => {
    for (const { rota, provocarErro } of rotas) {
      await page.goto(rota);
      await esperarPaginaPronta(page);
      if (provocarErro) await provocarErro(page);
      // Passo 2: procurar os textos genéricos em inglês.
      const texto = await page.locator('body').innerText();
      const achado = TEXTOS_EM_INGLES.exec(texto);
      if (achado) encontrados.push(`${rota}: «${achado[0]}»`);
    }
  };
  await percorrer(deVisitante);
  await iniciarSessao(page, dados.utilizador);
  await percorrer(autenticadas);

  expect(encontrados).toEqual([]);
});

/** Conteúdo que, se fosse interpretado como HTML, criava uma imagem e corria código. */
const CONTEUDO_PERIGOSO = '<img src=x onerror="window.__xss=1">';

/** Verifica que o conteúdo perigoso não correu nem criou nenhuma imagem na página. */
async function verificarSemExecucao(page: Page): Promise<void> {
  expect(await page.evaluate(() => (window as { __xss?: number }).__xss)).toBeUndefined();
  await expect(page.locator('img[src="x"]')).toHaveCount(0);
}

test('ST-WEB-TR-03 — Conteúdo dos utilizadores apresentado como texto', async ({
  page,
  abrirOutraPagina,
}) => {
  const cd = await criarContaConfirmada('CD', CONTEUDO_PERIGOSO);
  const t3 = await criarContaComNomeUnico('T3');
  const viagem = await criarViagem(cd, { origem: `${CONTEUDO_PERIGOSO} ${sufixoUnico()}` });
  const mensagem = `${CONTEUDO_PERIGOSO} mensagem`;
  await enviarMensagem(cd, t3, mensagem);

  // Passo 1: T3 abre o perfil de CD.
  await iniciarSessao(page, t3);
  await page.goto(`/utilizadores/${idDe(cd)}`);
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(CONTEUDO_PERIGOSO);
  await verificarSemExecucao(page);

  // Passo 2: CD abre `/viagens`.
  const paginaCondutor = await abrirOutraPagina();
  await iniciarSessao(paginaCondutor, cd);
  await paginaCondutor.goto('/viagens');
  await expect(paginaCondutor.getByText(viagem.origem)).toBeVisible();
  await verificarSemExecucao(paginaCondutor);

  // Passo 3: a conversa e a pesquisa.
  await page.goto(`/mensagens?destinatario=${idDe(cd)}`);
  await expect(page.locator('[aria-live="polite"]').getByText(mensagem)).toBeVisible();
  await verificarSemExecucao(page);
  await page.goto('/pesquisa');
  await page.locator('#origem').fill(viagem.origem);
  await page.getByRole('button', { name: 'Pesquisar' }).click();
  await expect(page.locator('li.viagem').filter({ hasText: viagem.origem })).toBeVisible();
  await verificarSemExecucao(page);
});

/**
 * Instante das 10:00 UTC do próximo dia 15 do `mes` (1 a 12) a seguir a hoje, sempre no futuro (a
 * API não aceita partidas no passado).
 */
function dezHorasUtcDoProximoDia15(mes: number): string {
  const agora = new Date();
  let ano = agora.getUTCFullYear();
  if (Date.UTC(ano, mes - 1, 15, 10) <= agora.getTime()) ano += 1;
  return new Date(Date.UTC(ano, mes - 1, 15, 10)).toISOString();
}

test.describe('browser noutro fuso', () => {
  // O browser fica em Nova Iorque (o Playwright muda o fuso pelo CDP, só no Chrome).
  test.use({ timezoneId: 'America/New_York' });

  test('ST-WEB-TR-04 — Datas em hora de Portugal', async ({ page }) => {
    const cd = await criarContaComNomeUnico('CD');
    // 10:00 UTC é 10:00 em Portugal no inverno (janeiro) e 11:00 no verão (julho).
    const inverno = await criarViagem(cd, { partidaEm: dezHorasUtcDoProximoDia15(1) });
    const verao = await criarViagem(cd, { partidaEm: dezHorasUtcDoProximoDia15(7) });
    await iniciarSessao(page, cd);

    await page.goto('/viagens');

    const hora = (viagem: Viagem) =>
      page.locator('li.item-viagem').filter({ hasText: viagem.origem }).locator('.hora');
    await expect(hora(inverno)).toHaveText('10:00');
    await expect(hora(verao)).toHaveText('11:00');
  });
});

test('ST-WEB-TR-05 — Servidor inacessível', async ({ page, context }) => {
  const cd = await criarContaComNomeUnico('CD');
  await page.goto('/entrar');
  await expect(page.locator('#email')).toBeVisible();

  // AUX-10 depois de a página abrir: a rede do browser cai.
  await context.setOffline(true);
  await preencherEntrada(page, cd.email, cd.palavraPasse);

  await esperarAlerta(page, SEM_SERVIDOR);
  // O formulário mantém-se, com os dados escritos.
  await expect(page).toHaveURL(/\/entrar$/);
  await expect(page.locator('#email')).toHaveValue(cd.email);
});

test('ST-WEB-TR-06 — Tempo real sem o token de sessão no endereço', async ({ page }) => {
  const cd = await criarContaComNomeUnico('CD');
  const pa = await criarContaComNomeUnico('PA');
  const viagem = await criarViagem(cd);
  // Registo da rede: pedidos de bilhete e ligações ao hub, pela ordem em que acontecem.
  const rede: string[] = [];
  page.on('request', (pedido) => {
    if (pedido.method() === 'POST' && pedido.url().endsWith('/api/v1/autenticacao/bilhete-hub'))
      rede.push('bilhete');
  });
  page.on('websocket', (ligacao) => {
    if (ligacao.url().includes('/hubs/pedidos')) rede.push(ligacao.url());
  });

  // Passo 1: iniciar sessão como CD e abrir os pedidos da viagem.
  await iniciarSessao(page, cd);
  await abrirComTempoReal(page, `/participacoes/${viagem.id}`);
  const token = await tokenDaSessao(page);

  // Passo 2: PA submete o pedido; aparece em 5 s ou menos.
  await pedirParticipacao(pa, viagem);
  await expect(page.locator('article.card').filter({ hasText: pa.nome })).toBeVisible({
    timeout: 5_000,
  });

  // Passo 3: cada ligação ao hub vem depois de um bilhete novo e só leva o bilhete.
  const ligacoes = rede.filter((entrada) => entrada !== 'bilhete');
  expect(ligacoes.length).toBeGreaterThan(0);
  // As comparações são feitas sem os valores (endereços com bilhete, token de sessão), para uma falha
  // não os escrever no log nem no relatório publicado (T4a-03).
  for (const [indice, entrada] of rede.entries()) {
    if (entrada === 'bilhete') continue;
    expect(rede[indice - 1] === 'bilhete', `bilhete novo antes da ligação ${indice}`).toBe(true);
    const endereco = new URL(entrada);
    expect(Boolean(endereco.searchParams.get('bilhete')), 'a ligação leva o bilhete').toBe(true);
    expect(endereco.searchParams.has('access_token')).toBe(false);
    expect(entrada.includes(token), 'o endereço da ligação não leva o token').toBe(false);
  }
});
