import { TestBed } from '@angular/core/testing';
import { MapaComponent } from './mapa.component';
import { PontoDaRota } from './models/rota';

/** Mapa da rota (RF-F008-03, RF-F008-07; AT-WEB-TR-03 para o texto dos locais). */
describe('MapaComponent', () => {
  const ponto = (ordem: number, local: string, latitude = 41.3, longitude = -8.2): PontoDaRota => ({
    ordem,
    tipo: ordem === 0 ? 'Origem' : 'DestinoViagem',
    local,
    latitude,
    longitude,
  });

  /** Partida, uma recolha e o destino, cada um num sítio diferente. */
  const tresPontos = (): PontoDaRota[] => [
    ponto(0, 'Porto', 41.15, -8.61),
    { ordem: 1, tipo: 'Recolha', local: 'Paredes', latitude: 41.2, longitude: -8.33 },
    ponto(2, 'Felgueiras', 41.36, -8.2),
  ];

  /** Cria o mapa com as entradas indicadas e devolve o elemento. */
  function criar(pontos: PontoDaRota[], geometria: number[][], aproximada = false) {
    const fixture = TestBed.createComponent(MapaComponent);
    fixture.componentRef.setInput('pontos', pontos);
    fixture.componentRef.setInput('geometria', geometria);
    fixture.componentRef.setInput('aproximada', aproximada);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  /** Espera que acabe a animação de zoom do Leaflet (0,25 s), que muda o zoom só no fim. */
  const esperarAnimacao = () => new Promise((resolver) => setTimeout(resolver, 400));

  /** Caminhos SVG desenhados pelo Leaflet: só a linha (os marcadores são elementos HTML). */
  const caminhos = (raiz: HTMLElement) => raiz.querySelectorAll('.leaflet-overlay-pane path');

  /** Marcadores dos pontos, pela ordem em que foram acrescentados ao mapa. */
  const marcadores = (raiz: HTMLElement) => [
    ...raiz.querySelectorAll<HTMLElement>('.leaflet-marker-icon'),
  ];

  /** Texto do balão aberto, ou undefined se não houver nenhum aberto. */
  const balao = (raiz: HTMLElement) =>
    raiz.querySelector('.leaflet-popup-content')?.textContent ?? undefined;

  const linhaReal = [
    [41.15, -8.61],
    [41.25, -8.4],
    [41.36, -8.2],
  ];

  it('desenha a linha e um marcador por ponto', () => {
    const raiz = criar(tresPontos(), linhaReal);
    expect(caminhos(raiz).length).toBe(1);
    expect(marcadores(raiz).length).toBe(3);
    expect(raiz.textContent).not.toContain('aproximada');
  });

  it('o nome do mapa remete para a lista sem dizer onde ela fica (W3: noutra coluna no detalhe)', () => {
    const raiz = criar(tresPontos(), []);
    expect(raiz.querySelector('.mapa')?.getAttribute('aria-label')).toBe(
      'Mapa com a rota e os pontos da viagem (os mesmos da lista dos pontos)',
    );
  });

  it('cada marcador mostra o número do ponto, igual ao da lista (RC23-18)', () => {
    const raiz = criar(tresPontos(), []);
    expect(marcadores(raiz).map((m) => m.textContent)).toEqual(['1', '2', '3']);
  });

  it('partida e destino têm o nó escuro; o ponto intermédio tem o nó branco (desenho A)', () => {
    const raiz = criar(tresPontos(), []);
    const escuros = marcadores(raiz).map(
      (m) => m.querySelector('.no-ponto')?.classList.contains('extremo') ?? null,
    );
    expect(escuros).toEqual([true, false, true]);
  });

  it('cada marcador tem nome acessível com o número, o tipo e o local, e entra no Tab', () => {
    const raiz = criar(tresPontos(), []);
    const [partida, recolha] = marcadores(raiz);
    expect(partida.getAttribute('aria-label')).toBe('1. Partida: Porto');
    expect(recolha.getAttribute('aria-label')).toBe('2. Recolha de passageiro: Paredes');
    expect(partida.getAttribute('role')).toBe('button');
    expect(partida.tabIndex).toBe(0);
  });

  it('clicar num marcador abre o balão com o tipo e o local', () => {
    const raiz = criar(tresPontos(), []);
    expect(balao(raiz)).toBeUndefined();
    marcadores(raiz)[1].dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(balao(raiz)).toBe('2. Recolha de passageiro: Paredes');
  });

  it('Enter no marcador com foco abre o mesmo balão (teclado)', () => {
    const raiz = criar(tresPontos(), []);
    const destino = marcadores(raiz)[2];
    destino.focus();
    destino.dispatchEvent(
      new KeyboardEvent('keypress', { key: 'Enter', keyCode: 13, bubbles: true }),
    );
    expect(balao(raiz)).toBe('3. Destino: Felgueiras');
  });

  it('ignora pares e pontos fora dos limites da Terra', () => {
    const raiz = criar(
      [ponto(0, 'Porto', 41.15, -8.61), ponto(1, 'Lugar estranho', 200, 0)],
      [
        [41.15, -8.61],
        [999, 0],
        [41.36, -8.2],
      ],
    );
    // A linha (com os dois pares válidos) e só o marcador válido.
    expect(caminhos(raiz).length).toBe(1);
    expect(marcadores(raiz).length).toBe(1);
  });

  it('a rota relida com o mesmo conteúdo não muda o zoom; uma rota diferente reenquadra (58-M3)', async () => {
    const fixture = TestBed.createComponent(MapaComponent);
    const rota = () => [ponto(0, 'Porto', 41.15, -8.61), ponto(1, 'Felgueiras', 41.36, -8.2)];
    fixture.componentRef.setInput('pontos', rota());
    // Sem as folhas de estilo da aplicação o mapa teria 0 px e o enquadramento não teria efeito.
    const caixa = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.mapa')!;
    caixa.style.width = '400px';
    caixa.style.height = '300px';
    fixture.detectChanges();
    // O utilizador amplia o mapa (acesso ao mapa privado só para simular o gesto).
    const mapa = fixture.componentInstance['mapa']!;
    const ampliado = mapa.getZoom() + 3;
    mapa.setZoom(ampliado, { animate: false });
    // Um aviso do hub relê a rota em fundo: objeto novo, conteúdo igual.
    fixture.componentRef.setInput('pontos', rota());
    fixture.detectChanges();
    await esperarAnimacao();
    expect(mapa.getZoom()).toBe(ampliado);
    // Uma rota com outro ponto volta a enquadrar todos os pontos.
    fixture.componentRef.setInput('pontos', [...rota(), ponto(2, 'Braga', 41.55, -8.42)]);
    fixture.detectChanges();
    await esperarAnimacao();
    expect(mapa.getZoom()).not.toBe(ampliado);
  });

  it('avisa quando a linha é aproximada', () => {
    const raiz = criar([ponto(0, 'Porto')], [], true);
    expect(raiz.textContent).toContain('A linha do mapa é aproximada');
  });

  it('a linha é contínua quando é real e tracejada quando é aproximada', () => {
    const fixture = TestBed.createComponent(MapaComponent);
    fixture.componentRef.setInput('pontos', tresPontos());
    fixture.componentRef.setInput('geometria', linhaReal);
    fixture.detectChanges();
    const raiz = fixture.nativeElement as HTMLElement;
    expect(caminhos(raiz)[0].getAttribute('stroke-dasharray')).toBeNull();
    // Só muda a indicação de aproximada: a linha tem de ser redesenhada tracejada.
    fixture.componentRef.setInput('aproximada', true);
    fixture.detectChanges();
    expect(caminhos(raiz)[0].getAttribute('stroke-dasharray')).toBeTruthy();
  });

  it('um local com HTML aparece como texto no marcador e no balão, nunca como elemento (AT-WEB-TR-03)', () => {
    const raiz = criar([ponto(0, '<img src=x onerror="alert(1)">')], []);
    const [marcador] = marcadores(raiz);
    marcador.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(raiz.querySelector('.leaflet-marker-pane img, .leaflet-popup-pane img')).toBeNull();
    expect(marcador.getAttribute('aria-label')).toBe('1. Partida: <img src=x onerror="alert(1)">');
    expect(balao(raiz)).toContain('<img src=x');
  });

  it('os mosaicos do fundo enviam a origem ao OpenStreetMap', async () => {
    const raiz = criar([ponto(0, 'Porto')], []);
    // O Leaflet cria as imagens dos mosaicos depois do primeiro desenho.
    await new Promise((resolver) => setTimeout(resolver, 50));
    const mosaicos = [...raiz.querySelectorAll<HTMLImageElement>('.leaflet-tile-pane img')];
    expect(mosaicos.length).toBeGreaterThan(0);
    // A política do OSM exige o Referer; o cabeçalho no-referrer do servidor não o envia.
    expect(mosaicos.every((img) => img.referrerPolicy === 'strict-origin-when-cross-origin')).toBe(
      true,
    );
  });
});
