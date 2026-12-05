import {
  AfterViewInit,
  Component,
  ElementRef,
  OnDestroy,
  effect,
  input,
  signal,
  viewChild,
} from '@angular/core';
import * as L from 'leaflet';
import { PontoDaRota } from './models/rota';
import { ePartidaOuDestino, nomeDoTipoDePonto } from './pontos-da-rota.component';

/** Cor escura da aplicação (a mesma dos nós da lista), usada na linha da rota. */
const COR_DA_LINHA = '#173c33';

/**
 * Mapa da rota (RF-F008-03, RF-F008-07): marcadores numerados pela ordem dos pontos e a linha
 * devolvida pela API, tracejada quando é aproximada (retas entre os pontos). O número de cada
 * marcador está sempre visível e é o mesmo da lista dos pontos (RC23-18), com a mesma cor:
 * partida e destino a escuro, os pontos dos passageiros a branco (desenho A). Tocar, clicar ou
 * premir Enter no marcador abre o número, o tipo e o local. A lista dos pontos
 * (`app-pontos-rota`) repete-os em texto, para quem não vê o mapa ou quando o fundo do mapa não
 * carrega. O nome do mapa remete para a lista sem dizer onde ela fica: no detalhe largo está
 * noutra coluna (desenho A, W3); nos outros ecrãs vem logo a seguir ao mapa.
 */
@Component({
  selector: 'app-mapa',
  template: `<div
      #mapa
      class="mapa"
      role="region"
      aria-label="Mapa com a rota e os pontos da viagem (os mesmos da lista dos pontos)"
    ></div>
    @if (aproximada()) {
      <p class="muted">A linha do mapa é aproximada: liga os pontos em reta.</p>
    }
    @if (fundoFalhou()) {
      <p role="status">Não foi possível carregar o fundo do mapa. Consulta a lista de pontos.</p>
    }`,
})
export class MapaComponent implements AfterViewInit, OnDestroy {
  /** Pontos da rota, já pela ordem da viagem. */
  readonly pontos = input<PontoDaRota[]>([]);
  /** Linha a desenhar, em pares [latitude, longitude]. */
  readonly geometria = input<number[][]>([]);
  /** Verdadeiro quando a linha são só retas entre os pontos. */
  readonly aproximada = input(false);

  readonly fundoFalhou = signal(false);
  private readonly elemento = viewChild.required<ElementRef<HTMLDivElement>>('mapa');
  private mapa?: L.Map;
  private camada?: L.LayerGroup;
  /** Pontos e linha do último desenho, em texto, para saber se a rota mudou mesmo (58-M3). */
  private ultimoDesenho = '';

  constructor() {
    // Volta a desenhar sempre que os pontos, a linha ou a indicação de aproximada mudam.
    effect(() => this.desenhar(this.pontos(), this.geometria(), this.aproximada()));
  }

  /** Cria o mapa depois de o elemento existir; o fundo vem do OpenStreetMap. */
  ngAfterViewInit() {
    this.mapa = L.map(this.elemento().nativeElement).setView([41.37, -8.2], 10);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '© OpenStreetMap contributors',
      maxZoom: 19,
      // A política de utilização do OSM exige o Referer; esta opção sobrepõe-se ao
      // cabeçalho «Referrer-Policy: no-referrer» do servidor e envia só a origem.
      referrerPolicy: 'strict-origin-when-cross-origin',
    })
      .on('tileerror', () => this.fundoFalhou.set(true))
      .addTo(this.mapa);
    this.desenhar(this.pontos(), this.geometria(), this.aproximada());
  }

  // Liberta a instância do mapa e os seus recursos ao sair do ecrã.
  ngOnDestroy() {
    this.mapa?.remove();
  }

  /**
   * Substitui a linha e os marcadores e ajusta o enquadramento a todos eles. Só o faz quando o
   * conteúdo da rota muda: a página relê a rota em fundo (aviso do tempo real, mesmo de outra
   * viagem) e devolve objetos novos com os mesmos dados; redesenhar aí tiraria ao utilizador o
   * zoom e a posição que escolheu (58-M3).
   */
  private desenhar(pontos: PontoDaRota[], geometria: number[][], aproximada: boolean) {
    if (!this.mapa) return;
    const desenho = JSON.stringify([pontos, geometria, aproximada]);
    if (desenho === this.ultimoDesenho) return;
    this.ultimoDesenho = desenho;
    this.camada?.remove();
    this.camada = L.layerGroup().addTo(this.mapa);
    const posicoes: L.LatLngTuple[] = [];

    const linha = geometria.filter(coordenadaValida).map(([lat, lng]): L.LatLngTuple => [lat, lng]);
    if (linha.length >= 2) {
      // Linha contínua quando segue as estradas; tracejada quando são só retas (aproximada).
      L.polyline(linha, {
        weight: 4,
        color: COR_DA_LINHA,
        dashArray: aproximada ? '8 8' : undefined,
      }).addTo(this.camada);
      posicoes.push(...linha);
    }

    for (const ponto of pontos) {
      if (!coordenadaValida([ponto.latitude, ponto.longitude])) continue;
      const posicao: L.LatLngTuple = [ponto.latitude, ponto.longitude];
      // Ex.: «2. Recolha de passageiro: Lixa». Vai no balão e é o nome do marcador no leitor de ecrã.
      const descricao = `${ponto.ordem + 1}. ${nomeDoTipoDePonto(ponto)}: ${ponto.local}`;
      // O balão vai como texto (textContent), nunca como HTML: o local foi escrito por um utilizador.
      const balao = document.createElement('span');
      balao.textContent = descricao;
      // O Leaflet torna o marcador focável (Tab) e abre o balão com clique, toque ou Enter.
      const marcador = L.marker(posicao, { icon: this.iconeDoPonto(ponto) })
        .bindPopup(balao)
        .addTo(this.camada);
      // setAttribute guarda o texto num atributo, sem o interpretar como HTML.
      marcador.getElement()?.setAttribute('aria-label', descricao);
      posicoes.push(posicao);
    }

    if (posicoes.length)
      this.mapa.fitBounds(L.latLngBounds(posicoes), { padding: [20, 20], maxZoom: 15 });
  }

  /**
   * Ícone do marcador: um círculo com o número do ponto, igual ao nó da lista (classes
   * `no-ponto` e `extremo` em styles.css). O elemento é criado aqui e o número entra por
   * textContent, para o Leaflet não ler HTML a partir de texto. O tamanho e a posição que o
   * Leaflet aplica são propriedades de estilo (CSSOM), que a CSP sem 'unsafe-inline' permite.
   * Recebe: o ponto da rota. Devolve: o ícone para o L.marker.
   */
  private iconeDoPonto(ponto: PontoDaRota): L.DivIcon {
    const no = document.createElement('span');
    no.className = ePartidaOuDestino(ponto) ? 'no-ponto extremo' : 'no-ponto';
    no.textContent = String(ponto.ordem + 1);
    return L.divIcon({
      html: no,
      className: 'marcador-ponto',
      iconSize: [27, 27],
      // O balão abre por cima do círculo, sem o tapar.
      popupAnchor: [0, -14],
    });
  }
}

/** Aceita só pares [latitude, longitude] numéricos e dentro dos limites da Terra. */
function coordenadaValida(par: number[]): boolean {
  const [lat, lng] = par;
  return (
    par.length >= 2 &&
    Number.isFinite(lat) &&
    Number.isFinite(lng) &&
    Math.abs(lat) <= 90 &&
    Math.abs(lng) <= 180
  );
}
