/**
 * Testes de sistema do frontend web, F001 — perfil próprio, ligações externas e perfil de outro
 * utilizador (especificação m4, §5.1, ST-WEB-F001-21 a 30). Cada teste cria as suas contas.
 */
import { randomUUID } from 'node:crypto';
import { Locator, Page } from '@playwright/test';
import { expect, test } from '../utilitarios/teste';
import { pedirApiComSucesso } from '../utilitarios/api';
import { Conta, criarContaConfirmada, idDe, tokenDe } from '../utilitarios/contas';
import {
  campoDaLista,
  esperarAlerta,
  esperarConfirmacao,
  iniciarSessao,
} from '../utilitarios/pagina';
import { avaliar, criarViagemConcluida } from '../utilitarios/viagens';

/** Abre `/perfil` e prime «Editar perfil» (modo de edição, com o formulário das ligações). */
async function abrirEdicao(page: Page): Promise<void> {
  await page.goto('/perfil');
  await page.getByRole('button', { name: 'Editar perfil' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Editar perfil');
}

/** Acrescenta uma ligação externa à conta pela API (preparação). */
async function acrescentarLigacao(conta: Conta, url: string, descricao: string): Promise<void> {
  await pedirApiComSucesso(
    'POST',
    '/utilizadores/me/ligacoes',
    201,
    { url, descricao },
    tokenDe(conta),
  );
}

/** A secção de gestão das ligações externas, no modo de edição. */
function gestaoLigacoes(page: Page): Locator {
  return page.getByRole('region', { name: 'Ligações externas' });
}

/** Texto com `n` caracteres, a começar por `inicio`. */
function textoCom(n: number, inicio: string): string {
  return inicio.padEnd(n, 'x');
}

test('ST-WEB-F001-21 — Consultar o próprio perfil', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  await iniciarSessao(page, condutor);

  await page.goto('/perfil');

  await expect(page.getByRole('heading', { level: 2 })).toHaveText(condutor.nome);
  await expect(page.getByText(condutor.email, { exact: true })).toBeVisible();
  await expect(campoDaLista(page, 'Curso')).toHaveText('Não indicado');
  await expect(campoDaLista(page, 'Instituição')).toHaveText('Não indicada');
  await expect(campoDaLista(page, 'Ligações externas')).toHaveText('Sem ligações externas');
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('Sem avaliações');
});

test('ST-WEB-F001-22 — Alterar os dados do perfil', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const sufixo = randomUUID().slice(0, 8);
  const nome = textoCom(100, `Nome ${sufixo} `);
  const curso = textoCom(150, `Curso ${sufixo} `);
  const instituicao = textoCom(150, `Instituição ${sufixo} `);
  await iniciarSessao(page, condutor);

  await abrirEdicao(page);
  await page.locator('#nome').fill(nome);
  await page.locator('#curso').fill(curso);
  await page.locator('#instituicao').fill(instituicao);
  await page.getByRole('button', { name: 'Guardar alterações' }).click();

  await esperarConfirmacao(page, 'Perfil atualizado.');
  for (const momento of ['antes de recarregar', 'depois de recarregar']) {
    await test.step(momento, async () => {
      await expect(page.getByRole('heading', { level: 2 })).toHaveText(nome);
      await expect(campoDaLista(page, 'Curso')).toHaveText(curso);
      await expect(campoDaLista(page, 'Instituição')).toHaveText(instituicao);
    });
    if (momento === 'antes de recarregar') await page.reload();
  }
});

/** Casos de ST-WEB-F001-23: campo, valor e mensagem junto do campo. */
const casosPerfilInvalido = [
  { caso: 'nome vazio', campo: 'nome', valor: '', mensagem: 'Indica o teu nome.' },
  { caso: 'nome só com espaços', campo: 'nome', valor: '   ', mensagem: 'Indica o teu nome.' },
  {
    caso: 'nome com 101 caracteres',
    campo: 'nome',
    valor: textoCom(101, 'Nome '),
    mensagem: 'O nome tem no máximo 100 caracteres.',
  },
  {
    caso: 'curso com 151 caracteres',
    campo: 'curso',
    valor: textoCom(151, 'Curso '),
    mensagem: 'O curso tem no máximo 150 caracteres.',
  },
  {
    caso: 'instituição com 151 caracteres',
    campo: 'instituicao',
    valor: textoCom(151, 'Instituição '),
    mensagem: 'A instituição tem no máximo 150 caracteres.',
  },
];

for (const { caso, campo, valor, mensagem } of casosPerfilInvalido) {
  test(`ST-WEB-F001-23 — Alterar o perfil com dados inválidos (${caso})`, async ({ page }) => {
    const condutor = await criarContaConfirmada('CD');
    // Dados anteriores conhecidos, para confirmar no fim que não mudaram.
    const anteriores = {
      nome: condutor.nome,
      curso: 'Curso anterior',
      instituicao: 'Instituição anterior',
    };
    await pedirApiComSucesso('PUT', '/utilizadores/me', 200, anteriores, tokenDe(condutor));
    await iniciarSessao(page, condutor);
    await abrirEdicao(page);

    await page.locator(`#${campo}`).fill(valor);
    await page.getByRole('button', { name: 'Guardar alterações' }).click();

    await expect(page.locator(`#erro-${campo}`)).toHaveText(mensagem);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Editar perfil');
    await expect(page.locator(`#${campo}`)).toBeVisible();

    // Passo 3: «Cancelar» e recarregar.
    await page.getByRole('button', { name: 'Cancelar' }).click();
    await page.reload();
    await expect(page.getByRole('heading', { level: 2 })).toHaveText(anteriores.nome);
    await expect(campoDaLista(page, 'Curso')).toHaveText(anteriores.curso);
    await expect(campoDaLista(page, 'Instituição')).toHaveText(anteriores.instituicao);
  });
}

test('ST-WEB-F001-24 — Adicionar ligação externa', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  await iniciarSessao(page, condutor);
  await abrirEdicao(page);

  await page.locator('#url').fill('https://exemplo.pt/perfil');
  await page.locator('#descricao').fill('Portefólio');
  await page.getByRole('button', { name: 'Adicionar ligação' }).click();
  await esperarConfirmacao(page, 'Ligação adicionada.');
  await expect(gestaoLigacoes(page)).toContainText('Tens 1 de 5.');

  await page.getByRole('button', { name: 'Voltar ao perfil' }).click();
  for (const momento of ['antes de recarregar', 'depois de recarregar']) {
    await test.step(momento, async () => {
      const ligacao = campoDaLista(page, 'Ligações externas').getByRole('link');
      await expect(ligacao).toHaveCount(1);
      await expect(ligacao).toHaveText('Portefólio');
      await expect(ligacao).toHaveAttribute('href', 'https://exemplo.pt/perfil');
      await expect(ligacao).toHaveAttribute('target', '_blank');
    });
    if (momento === 'antes de recarregar') await page.reload();
  }
});

/** Casos de ST-WEB-F001-25: valores do endereço e da descrição, campo com erro e mensagem. */
const casosLigacaoInvalida = [
  {
    caso: 'endereço vazio',
    url: '',
    descricao: '',
    campo: 'url',
    mensagem: 'Indica o endereço da ligação.',
  },
  {
    caso: 'endereço javascript:alert(1)',
    url: 'javascript:alert(1)',
    descricao: '',
    campo: 'url',
    mensagem: 'Indica um endereço completo, a começar por http:// ou https://.',
  },
  {
    caso: 'endereço exemplo.pt',
    url: 'exemplo.pt',
    descricao: '',
    campo: 'url',
    mensagem: 'Indica um endereço completo, a começar por http:// ou https://.',
  },
  {
    caso: 'descrição com 101 caracteres',
    url: 'https://exemplo.pt/perfil',
    descricao: textoCom(101, 'Descrição '),
    campo: 'descricao',
    mensagem: 'A descrição tem no máximo 100 caracteres.',
  },
];

for (const { caso, url, descricao, campo, mensagem } of casosLigacaoInvalida) {
  test(`ST-WEB-F001-25 — Ligação externa inválida (${caso})`, async ({ page }) => {
    const condutor = await criarContaConfirmada('CD');
    await iniciarSessao(page, condutor);
    await abrirEdicao(page);

    await page.locator('#url').fill(url);
    await page.locator('#descricao').fill(descricao);
    await page.getByRole('button', { name: 'Adicionar ligação' }).click();

    await expect(page.locator(`#erro-${campo}`)).toHaveText(mensagem);
    // A lista não muda: continua sem ligações (a lista de erros do campo também é uma lista, por isso
    // contam-se as ligações, não os elementos de lista).
    await expect(gestaoLigacoes(page)).toContainText('Tens 0 de 5.');
    await expect(gestaoLigacoes(page).getByText('Ainda não tens ligações externas.')).toBeVisible();
    await expect(gestaoLigacoes(page).getByRole('link')).toHaveCount(0);
  });
}

test('ST-WEB-F001-26 — Máximo de ligações atingido', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  for (let i = 1; i <= 4; i++)
    await acrescentarLigacao(condutor, `https://exemplo.pt/${i}`, `Ligação ${i}`);
  await iniciarSessao(page, condutor);
  await abrirEdicao(page);

  await page.locator('#url').fill('https://exemplo.pt/5');
  await page.locator('#descricao').fill('Ligação 5');
  await page.getByRole('button', { name: 'Adicionar ligação' }).click();

  await expect(gestaoLigacoes(page)).toContainText('Tens 5 de 5.');
  await esperarConfirmacao(
    page,
    'Atingiste o máximo de 5 ligações. Remove uma para acrescentares outra.',
  );
  await expect(page.locator('#url')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Adicionar ligação' })).toHaveCount(0);
});

test('ST-WEB-F001-27 — Máximo atingido noutra sessão', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  for (let i = 1; i <= 4; i++)
    await acrescentarLigacao(condutor, `https://exemplo.pt/${i}`, `Ligação ${i}`);
  await iniciarSessao(page, condutor);
  await abrirEdicao(page);
  await expect(gestaoLigacoes(page).getByRole('link')).toHaveCount(4);
  // A quinta ligação é adicionada pela API depois de a página abrir.
  await acrescentarLigacao(condutor, 'https://exemplo.pt/5', 'Ligação 5');

  await page.locator('#url').fill('https://exemplo.pt/6');
  await page.locator('#descricao').fill('Ligação 6');
  await page.getByRole('button', { name: 'Adicionar ligação' }).click();

  await esperarAlerta(page, 'O perfil já tem o número máximo de ligações.');
  await expect(gestaoLigacoes(page).getByRole('link')).toHaveCount(5);
});

test('ST-WEB-F001-28 — Remover ligação externa', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  await acrescentarLigacao(condutor, 'https://exemplo.pt/perfil', 'Portefólio');
  await iniciarSessao(page, condutor);
  await abrirEdicao(page);
  const ligacao = gestaoLigacoes(page).getByRole('link', { name: 'Portefólio' });
  // O botão tem o nome acessível «Remover Portefólio»; o texto à vista é «Remover».
  const remover = gestaoLigacoes(page).getByRole('button', { name: 'Remover Portefólio' });

  await remover.click();
  await expect(gestaoLigacoes(page).getByText('Remover esta ligação?')).toBeVisible();

  await gestaoLigacoes(page).getByRole('button', { name: 'Não', exact: true }).click();
  await expect(ligacao).toBeVisible();

  await remover.click();
  await gestaoLigacoes(page).getByRole('button', { name: 'Sim, remover' }).click();
  await esperarConfirmacao(page, 'Ligação removida.');

  // Passo 5: recarregar (volta ao perfil, fora do modo de edição).
  await page.reload();
  await expect(campoDaLista(page, 'Ligações externas')).toHaveText('Sem ligações externas');
});

test('ST-WEB-F001-29 — Consultar o perfil de outro utilizador', async ({ page }) => {
  const condutor = await criarContaConfirmada('CD');
  const passageiro = await criarContaConfirmada('PA');
  const terceiro = await criarContaConfirmada('T3');
  await pedirApiComSucesso(
    'PUT',
    '/utilizadores/me',
    200,
    { nome: condutor.nome, curso: 'Engenharia Informática', instituicao: 'ESTG' },
    tokenDe(condutor),
  );
  await acrescentarLigacao(condutor, 'https://exemplo.pt/perfil', 'Portefólio');
  // Uma avaliação de 4, para a classificação ter valor: viagem concluída com PA, que avalia CD.
  const viagem = await criarViagemConcluida(condutor, passageiro);
  await avaliar(passageiro, condutor, viagem, 4);
  await iniciarSessao(page, terceiro);

  await page.goto(`/utilizadores/${idDe(condutor)}`);

  await expect(page.getByRole('heading', { level: 2 })).toHaveText(condutor.nome);
  await expect(campoDaLista(page, 'Curso')).toHaveText('Engenharia Informática');
  await expect(campoDaLista(page, 'Instituição')).toHaveText('ESTG');
  const ligacao = campoDaLista(page, 'Ligações externas').getByRole('link');
  await expect(ligacao).toHaveText('Portefólio');
  await expect(ligacao).toHaveAttribute('href', 'https://exemplo.pt/perfil');
  await expect(campoDaLista(page, 'Avaliações')).toHaveText('4,0 / 5 (1 avaliação)');
  await expect(page.locator('body')).not.toContainText(condutor.email);
});

/** Casos de ST-WEB-F001-30: identificador no endereço. */
const casosPerfilInexistente = [
  { caso: 'A, UUID sem conta', id: randomUUID() },
  { caso: 'B, abc', id: 'abc' },
];

for (const { caso, id } of casosPerfilInexistente) {
  test(`ST-WEB-F001-30 — Perfil de utilizador inexistente (caso ${caso})`, async ({ page }) => {
    const terceiro = await criarContaConfirmada('T3');
    await iniciarSessao(page, terceiro);

    await page.goto(`/utilizadores/${id}`);

    await esperarAlerta(page, 'Perfil não encontrado.');
    await expect(page.getByRole('link', { name: 'Voltar ao início', exact: true })).toBeVisible();
  });
}
