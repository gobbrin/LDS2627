/**
 * Auxiliares de teste de acessibilidade do web.
 */

/**
 * Devolve o texto que um leitor de ecrã lê como descrição do elemento com o foco: junta o texto
 * dos elementos indicados no seu `aria-describedby` (vazio se não houver). Serve para provar que,
 * depois de submeter com erros, o campo focado traz o seu erro (RC28-05).
 */
export function descricaoDoFoco(): string {
  const ids = document.activeElement?.getAttribute('aria-describedby') ?? '';
  return ids
    .split(' ')
    .map((id) => document.getElementById(id)?.textContent ?? '')
    .join(' ');
}

/**
 * Conta os erros de campo marcados como alerta. Deve ser sempre 0 (RC28-05): só o erro do servidor,
 * um por formulário, é um alerta.
 */
export function alertasDeCampo(raiz: HTMLElement): number {
  return raiz.querySelectorAll('app-erro-formulario [role="alert"]').length;
}

/**
 * Simula a moldura da aplicação (`app.ts`), que os testes de página não montam: acrescenta no
 * início do documento um `<main id="conteudo">`, como o do `App`. Assim um campo de página com o
 * mesmo `id` deixa de ser encontrado por `getElementById` e o teste apanha o foco perdido no
 * `<main>` (V6-02, V6-04). Devolve o elemento; o teste remove-o no fim (`moldura.remove()`).
 */
export function simularMolduraDaAplicacao(): HTMLElement {
  const main = document.createElement('main');
  main.id = 'conteudo';
  main.tabIndex = -1;
  document.body.prepend(main);
  return main;
}
