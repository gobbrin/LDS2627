import { routes } from './app.routes';

/**
 * Tempo máximo do primeiro teste, em ms. Carrega as 20 páginas uma a uma, cada uma um ficheiro
 * à parte pedido ao Karma e instrumentado para a cobertura. Com a máquina carregada, isso passou
 * dos 5 s do Jasmine por omissão e o teste falhou sem haver erro. O limite é generoso de
 * propósito: num teste que passa, acaba logo que as páginas carregam (como o `EsperaMaxima`
 * dos testes do backend).
 */
const ESPERA_MAXIMA_MS = 60_000;

/**
 * Todas as rotas de `app.routes.ts` carregam uma página. Serve também a cobertura: o
 * relatório do Karma só conta os ficheiros que algum teste carregou, e assim uma página sem
 * testes aparece com 0 % em vez de desaparecer do total.
 */
describe('Rotas da aplicação', () => {
  it(
    'cada rota com carregamento diferido devolve um componente',
    async () => {
      const comCarregamento = routes.filter((rota) => rota.loadComponent);
      expect(comCarregamento.length).toBe(routes.length);
      for (const rota of comCarregamento) {
        const componente = await rota.loadComponent!();
        expect(typeof componente)
          .withContext(rota.path ?? '')
          .toBe('function');
      }
    },
    ESPERA_MAXIMA_MS,
  );

  it('a rota desconhecida é a última, para não esconder as outras', () => {
    expect(routes[routes.length - 1].path).toBe('**');
  });
});
