/**
 * Testes de sistema do frontend web, F001 — página inicial, registo, confirmação e reenvio da ligação
 * (especificação m4, §5.1, ST-WEB-F001-01 a 13). Cada teste cria as suas contas.
 */
import { randomBytes } from 'node:crypto';
import { Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import {
  expirarLigacao,
  falharEmail,
  numeroDeTokens,
  passarLimiteDeReenvio,
  ultimoToken,
} from '../utilitarios/canal-de-teste';
import {
  criarContaConfirmada,
  criarContaPorConfirmar,
  emailUnico,
  palavraPasseValida,
} from '../utilitarios/contas';
import {
  esperarAlerta,
  esperarConfirmacao,
  esperarSemAlertas,
  menuLateral,
  observarPedidosApi,
  preencherEntrada,
} from '../utilitarios/pagina';

/** Dados do formulário de registo. */
interface DadosRegisto {
  nome: string;
  email: string;
  password: string;
  confirmacao: string;
}

/** Dados de registo válidos, com email único e `P-VALIDA` nos dois campos. */
function registoValido(): DadosRegisto {
  const password = palavraPasseValida();
  return { nome: 'Conta de Teste', email: emailUnico('NC'), password, confirmacao: password };
}

/** Abre `/registo`, preenche os quatro campos e prime «Criar conta». */
async function registarNoFormulario(page: Page, dados: DadosRegisto): Promise<void> {
  await page.goto('/registo');
  await page.locator('#nome').fill(dados.nome);
  await page.locator('#email').fill(dados.email);
  await page.locator('#password').fill(dados.password);
  await page.locator('#confirmacao').fill(dados.confirmacao);
  await page.getByRole('button', { name: 'Criar conta' }).click();
}

/** Abre `/reenviar-confirmacao`, preenche o email e prime «Enviar nova ligação». */
async function pedirReenvio(page: Page, email: string): Promise<void> {
  await page.goto('/reenviar-confirmacao');
  await page.locator('#email').fill(email);
  await page.getByRole('button', { name: 'Enviar nova ligação' }).click();
}

/** Endereço do frontend, o mesmo do `baseURL` da configuração do Playwright. */
const FRONTEND = 'http://localhost:4200';

/**
 * Abre a ligação de confirmação do email com o token indicado. Muda o endereço dentro da página
 * (`location.assign`) em vez de usar `page.goto`, porque o passo do `page.goto` mostra o endereço, com o
 * token, no relatório HTML publicado (T4a-03). Espera pelo carregamento da página nova, como o `goto`.
 */
async function abrirLigacao(page: Page, token: string): Promise<void> {
  const endereco = `${FRONTEND}/confirmar-conta?token=${encodeURIComponent(token)}`;
  const carregada = page.waitForEvent('load');
  // O setTimeout deixa o evaluate acabar antes de a navegação destruir a página atual.
  await page.evaluate((destino) => {
    setTimeout(() => window.location.assign(destino), 0);
  }, endereco);
  await carregada;
}

/**
 * Caminho da página aberta, com a parte do pedido (`?token=…`) trocada por «?(omitido)», para uma
 * comparação falhada não escrever o token no log (T4a-03).
 */
function caminhoSemToken(page: Page): string {
  const endereco = new URL(page.url());
  return endereco.search ? `${endereco.pathname}?(omitido)` : endereco.pathname;
}

const titulo = (page: Page) => page.getByRole('heading', { level: 1 });

test('ST-WEB-F001-01 — Página inicial para visitantes', async ({ page }) => {
  await page.goto('/');

  await expect(titulo(page)).toContainText('O caminho para o campus');
  await expect(page.getByRole('link', { name: 'Criar conta', exact: true })).toHaveAttribute(
    'href',
    '/registo',
  );
  await expect(
    page.getByRole('link', { name: 'Entrar na comunidade', exact: true }),
  ).toHaveAttribute('href', '/entrar');
  await expect(menuLateral(page)).toHaveCount(0);
});

test('ST-WEB-F001-02 — Registo com dados válidos', async ({ page }) => {
  const dados = registoValido();

  await registarNoFormulario(page, dados);

  await expect(titulo(page)).toHaveText('Verifica o teu email.');
  const texto = page.getByText(`Pedimos o envio da ligação para ${dados.email}`);
  await expect(texto).toBeVisible();
  await expect(texto).toContainText('24 horas');
  await expect(page.getByRole('link', { name: 'Pede uma nova', exact: true })).toBeVisible();

  // Um início de sessão com a conta acabada de criar é recusado.
  await page.goto('/entrar');
  await preencherEntrada(page, dados.email, dados.password);
  await esperarAlerta(page, 'Conta por confirmar.');
});

/** Casos de ST-WEB-F001-03: campo, valor e mensagem esperada junto do campo. */
const casosRegistoInvalido: {
  caso: string;
  campo: keyof DadosRegisto;
  valor: string;
  mensagem: string;
}[] = [
  { caso: 'nome vazio', campo: 'nome', valor: '', mensagem: 'Indica o teu nome.' },
  {
    caso: 'nome com 101 caracteres',
    campo: 'nome',
    valor: 'n'.repeat(101),
    mensagem: 'O nome tem no máximo 100 caracteres.',
  },
  { caso: 'email vazio', campo: 'email', valor: '', mensagem: 'Indica o teu email académico.' },
  {
    caso: 'email nao-e-email',
    campo: 'email',
    valor: 'nao-e-email',
    mensagem: 'Indica um email válido.',
  },
  {
    caso: 'palavra-passe vazia',
    campo: 'password',
    valor: '',
    mensagem: 'Indica uma palavra-passe.',
  },
  {
    caso: 'palavra-passe abc12',
    campo: 'password',
    valor: 'abc12',
    mensagem: 'Usa pelo menos 8 caracteres, com uma letra e um dígito.',
  },
  {
    caso: 'palavra-passe abcdefgh',
    campo: 'password',
    valor: 'abcdefgh',
    mensagem: 'Usa pelo menos 8 caracteres, com uma letra e um dígito.',
  },
  {
    caso: 'confirmação vazia',
    campo: 'confirmacao',
    valor: '',
    mensagem: 'Repete a palavra-passe.',
  },
  {
    caso: 'confirmação diferente',
    campo: 'confirmacao',
    valor: 'Diferente-123',
    mensagem: 'As palavras-passe não coincidem.',
  },
];

for (const { caso, campo, valor, mensagem } of casosRegistoInvalido) {
  test(`ST-WEB-F001-03 — Registo com campos inválidos (${caso})`, async ({ page }) => {
    const pedidos = observarPedidosApi(page);
    const dados = { ...registoValido(), [campo]: valor };

    await registarNoFormulario(page, dados);

    await expect(page.locator(`#erro-${campo}`)).toHaveText(mensagem);
    await expect(page.locator(`#${campo}`)).toHaveAttribute('aria-invalid', 'true');
    await expect(titulo(page)).toHaveText('Cria a tua conta.');
    expect(pedidos).toEqual([]);
  });
}

test('ST-WEB-F001-04 — Registo com domínio de email não permitido', async ({ page }) => {
  await registarNoFormulario(page, { ...registoValido(), email: 'teste@gmail.com' });

  await esperarAlerta(page, 'É necessário um email académico permitido.');
  await expect(titulo(page)).toHaveText('Cria a tua conta.');
  await expect(page.getByRole('button', { name: 'Criar conta' })).toBeVisible();
});

test('ST-WEB-F001-05 — Registo com email já usado', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');

  await registarNoFormulario(page, { ...registoValido(), email: condutor.email });

  await esperarAlerta(page, 'Email já registado.');
  await expect(titulo(page)).toHaveText('Cria a tua conta.');
  await expect(page.getByRole('button', { name: 'Criar conta' })).toBeVisible();
});

test('ST-WEB-F001-06 — Falha no envio do email de confirmação', async ({ page }) => {
  const dados = registoValido();
  await falharEmail(dados.email, true); // AUX-09

  // Passo 2: o registo é aceite (202) mesmo com o email a falhar em segundo plano.
  await registarNoFormulario(page, dados);
  await expect(titulo(page)).toHaveText('Verifica o teu email.');
  await expect(page.getByText(`Pedimos o envio da ligação para ${dados.email}`)).toBeVisible();
  await expect(page.getByRole('link', { name: 'Pede uma nova', exact: true })).toBeVisible();
  // Nenhuma mensagem de falha: todos os alertas da página estão vazios.
  await esperarSemAlertas(page);
  // Confirma que a falha simulada aconteceu: nenhum email chegou.
  expect(await numeroDeTokens(dados.email)).toBe(0);

  // Passo 3: AUX-04, desligar AUX-09 e pedir uma nova ligação em «Pede uma nova».
  await passarLimiteDeReenvio(dados.email);
  await falharEmail(dados.email, false);
  await page.getByRole('link', { name: 'Pede uma nova', exact: true }).click();
  await expect(page.locator('#email')).toHaveValue(dados.email);
  await page.getByRole('button', { name: 'Enviar nova ligação' }).click();
  await expect(titulo(page)).toHaveText('Pedido recebido.');
  await expect.poll(() => numeroDeTokens(dados.email)).toBe(1);
});

test('ST-WEB-F001-07 — Confirmação dentro do prazo', async ({ page }) => {
  const conta = await criarContaPorConfirmar('NC');

  await abrirLigacao(page, conta.tokenConfirmacao);

  await expect.poll(() => caminhoSemToken(page)).toBe('/entrar');
  await esperarConfirmacao(page, 'Conta confirmada. Já podes entrar.');
  // O início de sessão passa a ser aceite.
  await page.goto('/entrar');
  await preencherEntrada(page, conta.email, conta.palavraPasse);
  await expect(page).toHaveURL(/\/inicio$/);
});

test('ST-WEB-F001-08 — Ligação de confirmação expirada', async ({ page }) => {
  const conta = await criarContaPorConfirmar('NC');
  await expirarLigacao(conta.email); // AUX-03

  await abrirLigacao(page, conta.tokenConfirmacao);

  await expect(titulo(page)).toHaveText('Esta ligação não pode ser usada.');
  await esperarAlerta(page, 'Esta ligação expirou. Pede uma nova ligação de confirmação.');
  await expect(page.getByRole('link', { name: 'Pedir nova ligação', exact: true })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Ir para a entrada', exact: true })).toBeVisible();
  // O início de sessão continua a ser recusado.
  await page.goto('/entrar');
  await preencherEntrada(page, conta.email, conta.palavraPasse);
  await esperarAlerta(page, 'Conta por confirmar.');
});

test('ST-WEB-F001-09 — Ligação de confirmação já usada', async ({ page }) => {
  // A conta confirmada usou já o token da ligação.
  const conta = await criarContaConfirmada('NC');

  await abrirLigacao(page, conta.tokenConfirmacao);

  await expect(titulo(page)).toHaveText('Esta ligação não pode ser usada.');
  await esperarAlerta(
    page,
    'Esta ligação já foi usada. Se a conta está confirmada, inicia sessão.',
  );
});

test('ST-WEB-F001-10 — Ligação de confirmação inválida (caso A, sem token)', async ({ page }) => {
  await page.goto('/confirmar-conta');

  await expect(titulo(page)).toHaveText('Esta ligação não pode ser usada.');
  await esperarAlerta(page, 'Esta ligação de confirmação não é válida. Pede uma nova ligação.');
});

test('ST-WEB-F001-10 — Ligação de confirmação inválida (caso B, token inventado)', async ({
  page,
}) => {
  await abrirLigacao(page, randomBytes(32).toString('hex').toUpperCase());

  await expect(titulo(page)).toHaveText('Esta ligação não pode ser usada.');
  await esperarAlerta(page, 'Ligação de confirmação inválida. Pede uma nova ligação.');
});

test('ST-WEB-F001-11 — Reenvio da ligação de confirmação', async ({ page }) => {
  const conta = await criarContaPorConfirmar('NC');
  const tokenAntigo = conta.tokenConfirmacao;
  await passarLimiteDeReenvio(conta.email); // AUX-04

  await pedirReenvio(page, conta.email);
  await expect(titulo(page)).toHaveText('Pedido recebido.');

  // Passo 3: o token novo (AUX-02).
  await expect.poll(() => numeroDeTokens(conta.email)).toBe(2);
  const tokenNovo = await ultimoToken(conta.email);
  // Compara sem os valores, para uma falha não os escrever no log (T4a-03).
  expect(tokenNovo === tokenAntigo, 'o token novo é diferente do antigo').toBe(false);

  await abrirLigacao(page, tokenAntigo);
  await expect(titulo(page)).toHaveText('Esta ligação não pode ser usada.');

  await abrirLigacao(page, tokenNovo);
  await expect.poll(() => caminhoSemToken(page)).toBe('/entrar');
  await esperarConfirmacao(page, 'Conta confirmada. Já podes entrar.');
});

test('ST-WEB-F001-12 — Reenvio para email sem conta', async ({ page }) => {
  // O texto da resposta: a confirmação com conteúdo (o aviso global vazio também tem role="status").
  const resposta = page.getByRole('status').filter({ hasText: /\S/ });

  await pedirReenvio(page, emailUnico('NC'));
  await expect(titulo(page)).toHaveText('Pedido recebido.');
  const textoSemConta = (await resposta.textContent())?.trim();

  const conta = await criarContaPorConfirmar('NC');
  await passarLimiteDeReenvio(conta.email); // AUX-04
  await pedirReenvio(page, conta.email);
  await expect(titulo(page)).toHaveText('Pedido recebido.');
  const textoComConta = (await resposta.textContent())?.trim();

  expect(textoSemConta).toBeTruthy();
  expect(textoComConta).toBe(textoSemConta);
});

test('ST-WEB-F001-13 — Reenvio com email malformado (caso A, vazio)', async ({ page }) => {
  await pedirReenvio(page, '');

  await expect(page.locator('#erro-email')).toHaveText('Indica o teu email académico.');
  await expect(titulo(page)).toHaveText('Pede uma nova ligação.');
});

test('ST-WEB-F001-13 — Reenvio com email malformado (caso B, nao-e-email)', async ({ page }) => {
  await pedirReenvio(page, 'nao-e-email');

  await expect(page.locator('#erro-email')).toHaveText('Indica um email válido.');
  await expect(titulo(page)).toHaveText('Pede uma nova ligação.');
});
