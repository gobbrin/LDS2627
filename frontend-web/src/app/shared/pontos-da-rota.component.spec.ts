import { TestBed } from '@angular/core/testing';
import { PontosDaRotaComponent } from './pontos-da-rota.component';
import { PontoDaRota } from './models/rota';

/** Lista dos pontos da rota (RF-F008-07, RF-F008-09; AT-WEB-TR-03 para o texto dos locais). */
describe('PontosDaRotaComponent', () => {
  const ponto = (ordem: number, tipo: string, local: string): PontoDaRota => ({
    ordem,
    tipo,
    local,
    latitude: 41.3,
    longitude: -8.2,
  });

  /** Cria a lista com os pontos indicados e devolve o elemento. */
  function criar(pontos: PontoDaRota[]) {
    const fixture = TestBed.createComponent(PontosDaRotaComponent);
    fixture.componentRef.setInput('pontos', pontos);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  /** Cada item da lista como [número do nó, local, tipo]. */
  const itens = (raiz: HTMLElement) =>
    [...raiz.querySelectorAll('ol > li')].map((li) => [
      li.querySelector('.no-ponto')?.textContent?.trim(),
      li.querySelector('.ponto-local')?.textContent?.trim(),
      li.querySelector('.ponto-tipo')?.textContent?.trim(),
    ]);

  it('mostra os pontos por ordem, com o número, o local em destaque e o tipo por baixo', () => {
    const raiz = criar([
      ponto(0, 'Origem', 'ESTG, Felgueiras'),
      ponto(1, 'Recolha', 'Lixa'),
      ponto(2, 'DestinoPassageiro', 'Penafiel'),
      ponto(3, 'DestinoViagem', 'Campanhã, Porto'),
    ]);
    expect(itens(raiz)).toEqual([
      ['1', 'ESTG, Felgueiras', 'Partida'],
      ['2', 'Lixa', 'Recolha de passageiro'],
      ['3', 'Penafiel', 'Saída de passageiro'],
      ['4', 'Campanhã, Porto', 'Destino'],
    ]);
    expect(raiz.querySelector('.ponto-local')?.tagName).toBe('STRONG');
  });

  it('partida e destino têm o nó escuro; os pontos intermédios têm o nó branco', () => {
    const raiz = criar([
      ponto(0, 'Origem', 'Porto'),
      ponto(1, 'Recolha', 'Maia'),
      ponto(2, 'DestinoViagem', 'Braga'),
    ]);
    const escuros = [...raiz.querySelectorAll('.no-ponto')].map((no) =>
      no.classList.contains('extremo'),
    );
    expect(escuros).toEqual([true, false, true]);
  });

  it('não diz de quem é o ponto: só o tipo (decisão de 30/11, pergunta 2 do desenho A)', () => {
    const raiz = criar([ponto(0, 'Origem', 'Porto'), ponto(1, 'Recolha', 'Maia')]);
    expect(raiz.textContent).not.toContain('o teu ponto');
  });

  it('um tipo desconhecido aparece como veio da API', () => {
    const raiz = criar([ponto(0, 'Outro', 'Porto')]);
    expect(itens(raiz)).toEqual([['1', 'Porto', 'Outro']]);
  });

  it('um local com HTML aparece como texto, nunca como elemento (AT-WEB-TR-03)', () => {
    const raiz = criar([ponto(0, 'Origem', '<img src=x onerror="alert(1)">')]);
    expect(raiz.querySelector('li img')).toBeNull();
    expect(raiz.querySelector('.ponto-local')?.textContent).toBe('<img src=x onerror="alert(1)">');
  });
});
