/**
 * O `test` do Playwright com duas ajudas a mais, usado por todos os ficheiros de `testes/`:
 *
 * - `abrirOutraPagina`, para um teste entrar com outra conta (AUX-11, outro contexto do browser, sem a
 *   sessão da primeira página). Os contextos abertos fecham-se no fim do teste.
 * - `violacoesCsp`, automática: junta as violações da Content Security Policy que o Chrome escreve na
 *   consola, em qualquer contexto do teste, e faz o teste falhar no fim se houver alguma.
 */
import { BrowserContext, expect, Page, test as testeBase } from '@playwright/test';

export { expect };

/** Ajudas acrescentadas ao `test` do Playwright. */
interface Ajudas {
  abrirOutraPagina: () => Promise<Page>;
  violacoesCsp: string[];
}

/**
 * Passa a registar em `violacoes` as mensagens da consola de `contexto` que são violações da CSP
 * (o Chrome escreve-as como erros com «Content Security Policy» no texto).
 */
function vigiarCsp(contexto: BrowserContext, violacoes: string[]): void {
  contexto.on('console', (mensagem) => {
    if (mensagem.type() === 'error' && mensagem.text().includes('Content Security Policy')) {
      violacoes.push(mensagem.text());
    }
  });
}

export const test = testeBase.extend<Ajudas>({
  // Automática: corre em todos os testes, mesmo nos que não a pedem.
  violacoesCsp: [
    async ({ context }, usar) => {
      const violacoes: string[] = [];
      vigiarCsp(context, violacoes);
      await usar(violacoes);
      expect(violacoes, 'violações da Content Security Policy').toEqual([]);
    },
    { auto: true },
  ],

  abrirOutraPagina: async ({ browser, violacoesCsp }, usar) => {
    const contextos: BrowserContext[] = [];
    await usar(async () => {
      const contexto = await browser.newContext();
      vigiarCsp(contexto, violacoesCsp);
      contextos.push(contexto);
      return contexto.newPage();
    });
    for (const contexto of contextos) await contexto.close();
  },
});
