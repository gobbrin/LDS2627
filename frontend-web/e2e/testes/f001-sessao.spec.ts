/**
 * Testes de sistema do frontend web, F001 — início e fim de sessão (especificação m4, §5.1,
 * ST-WEB-F001-14 a 20). Cada teste cria as suas contas.
 */
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { pedirApi, pedirApiComSucesso } from '../utilitarios/api';
import { criarContaConfirmada, criarContaPorConfirmar, emailUnico } from '../utilitarios/contas';
import {
  esperarAlerta,
  iniciarSessao,
  menuLateral,
  observarPedidosApi,
  preencherEntrada,
  tokenDaSessao,
} from '../utilitarios/pagina';

/** Verifica que o separador não tem sessão: nada guardado e sem menu lateral. */
async function esperarSemSessao(page: Page) {
  const guardadas = await page.evaluate(() => Object.keys(sessionStorage));
  expect(guardadas.filter((chave) => chave.startsWith('campus-carpool:sessao:'))).toEqual([]);
  await expect(menuLateral(page)).toHaveCount(0);
}

test('ST-WEB-F001-14 — Início de sessão válido', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');

  await page.goto('/entrar');
  await preencherEntrada(page, condutor.email, condutor.palavraPasse);

  await expect(page).toHaveURL(/\/inicio$/);
  const menu = menuLateral(page);
  await expect(menu.getByRole('link', { name: 'As minhas viagens', exact: true })).toBeVisible();
  await expect(menu.getByRole('link', { name: 'Perfil', exact: true })).toBeVisible();
  await expect(menu.getByRole('button', { name: 'Terminar sessão' })).toBeVisible();
});

test('ST-WEB-F001-15 — Credenciais incorretas', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const tentativas = [
    { caso: 'palavra-passe errada', email: condutor.email },
    { caso: 'email sem conta', email: emailUnico('CD') },
  ];

  for (const { caso, email } of tentativas) {
    await test.step(caso, async () => {
      await page.goto('/entrar');
      await preencherEntrada(page, email, 'Errada-123');

      await esperarAlerta(page, 'Credenciais inválidas.');
      await expect(page).toHaveURL(/\/entrar$/);
      await expect(page.locator('#password')).toHaveValue('');
      await esperarSemSessao(page);
    });
  }
});

test('ST-WEB-F001-16 — Início de sessão com conta por confirmar', async ({ page }) => {
  const conta = await criarContaPorConfirmar('NC');

  await page.goto('/entrar');
  await preencherEntrada(page, conta.email, conta.palavraPasse);
  await esperarAlerta(page, 'Conta por confirmar.');
  await esperarSemSessao(page);

  await page.getByRole('link', { name: 'Pedir nova ligação', exact: true }).click();
  await expect(page).toHaveURL(/\/reenviar-confirmacao$/);
  await expect(page.locator('#email')).toHaveValue(conta.email);
});

test('ST-WEB-F001-17 — Início de sessão com campos inválidos (caso A, campos vazios)', async ({
  page,
}) => {
  const pedidos = observarPedidosApi(page);

  await page.goto('/entrar');
  await page.getByRole('button', { name: 'Entrar', exact: true }).click();

  await expect(page.locator('#erro-email')).toHaveText('Indica o teu email académico.');
  await expect(page.locator('#erro-password')).toHaveText('Indica a tua palavra-passe.');
  expect(pedidos).toEqual([]);
});

test('ST-WEB-F001-17 — Início de sessão com campos inválidos (caso B, nao-e-email)', async ({
  page,
}) => {
  const pedidos = observarPedidosApi(page);

  await page.goto('/entrar');
  // A palavra-passe vai preenchida, para só o email impedir o envio.
  await preencherEntrada(page, 'nao-e-email', 'Qualquer-123');

  await expect(page.locator('#erro-email')).toHaveText('Indica um email válido.');
  expect(pedidos).toEqual([]);
});

test('ST-WEB-F001-18 — Terminar sessão', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  await iniciarSessao(page, condutor);
  const token = await tokenDaSessao(page); // AUX-13

  await menuLateral(page).getByRole('button', { name: 'Terminar sessão' }).click();
  await expect(page).toHaveURL(/:4200\/$/);

  const eu = await pedirApi('GET', '/autenticacao/me', undefined, token);
  expect(eu.estado).toBe(401);

  await page.goto('/perfil');
  await expect(page).toHaveURL(/\/entrar(\?|$)/);
});

test('ST-WEB-F001-19 — Área reservada sem sessão', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');

  await page.goto('/viagens');
  await expect(page).toHaveURL(/\/entrar\?/);
  const endereco = new URL(page.url());
  expect(endereco.pathname).toBe('/entrar');
  expect(endereco.searchParams.get('regresso')).toBe('/viagens');

  await preencherEntrada(page, condutor.email, condutor.palavraPasse);
  await expect(page).toHaveURL(/\/viagens$/);
  expect(new URL(page.url()).pathname).toBe('/viagens');
});

test('ST-WEB-F001-20 — Sessão revogada durante a utilização', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  await iniciarSessao(page, condutor);
  // AUX-12: a sessão aberta no browser é revogada pela API.
  await pedirApiComSucesso(
    'POST',
    '/autenticacao/logout',
    204,
    undefined,
    await tokenDaSessao(page),
  );

  await page.goto('/perfil');

  // Navegação para /entrar (o caminho; a guarda pode juntar `?regresso=`).
  await expect(page).toHaveURL(/\/entrar(\?|$)/);
  await esperarAlerta(page, 'A sessão não é válida. Inicia sessão novamente.');
  await expect(menuLateral(page)).toHaveCount(0);
});
