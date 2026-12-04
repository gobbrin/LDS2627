/**
 * Regras de `styles.css` que se veem no browser (o Karma carrega a folha de estilos global).
 * Achados RC28-08 (cursor dos botões desativados) e RC28-09 (contraste dos números da entrada).
 */
describe('Estilos globais', () => {
  let contentor: HTMLElement;

  beforeEach(() => {
    contentor = document.createElement('div');
    document.body.appendChild(contentor);
  });
  afterEach(() => contentor.remove());

  it('um botão desativado não mostra o cursor de espera (RC28-08)', () => {
    contentor.innerHTML = '<button type="button" disabled>Anterior</button>';
    const botao = contentor.querySelector('button')!;
    expect(getComputedStyle(botao).cursor).toBe('not-allowed');
  });

  it('os números da página inicial têm contraste de pelo menos 4,5:1 (RC28-09)', () => {
    contentor.innerHTML = '<div class="principles"><span>01</span></div>';
    const numero = contentor.querySelector('span')!;
    // #5c6f63 sobre o fundo #f7f8f2: 5,03:1.
    expect(getComputedStyle(numero).color).toBe('rgb(92, 111, 99)');
  });
});
