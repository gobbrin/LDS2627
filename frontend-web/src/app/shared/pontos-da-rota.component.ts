import { Component, input } from '@angular/core';
import { PontoDaRota } from './models/rota';

/**
 * O que a lista precisa de cada ponto: a ordem, o tipo e o local (sem as coordenadas). Assim o
 * detalhe da viagem também mostra a partida e o destino quando a rota falha (desenho A, 8d).
 */
export type PontoDaLista = Pick<PontoDaRota, 'ordem' | 'tipo' | 'local'>;

/** Nomes dos tipos de ponto devolvidos pela API, para a lista e para os marcadores do mapa. */
const NOME_DO_TIPO: Record<string, string> = {
  Origem: 'Partida',
  Recolha: 'Recolha de passageiro',
  DestinoPassageiro: 'Saída de passageiro',
  DestinoViagem: 'Destino',
};

/**
 * Nome do tipo do ponto para mostrar ao utilizador («Partida», «Recolha de passageiro»…).
 * Recebe: o ponto da rota. Devolve: o nome em português, ou o tipo tal como veio da API se for
 * um tipo que o frontend ainda não conhece.
 */
export function nomeDoTipoDePonto(ponto: PontoDaLista): string {
  return NOME_DO_TIPO[ponto.tipo] ?? ponto.tipo;
}

/**
 * Diz se o ponto é a partida ou o destino da viagem. Estes dois têm o nó escuro, na lista e no
 * mapa; os pontos dos passageiros (recolhas e saídas) têm o nó branco (desenho A).
 * Recebe: o ponto da rota. Devolve: verdadeiro para a origem e para o destino da viagem.
 */
export function ePartidaOuDestino(ponto: PontoDaLista): boolean {
  return ponto.tipo === 'Origem' || ponto.tipo === 'DestinoViagem';
}

/**
 * Lista dos pontos da rota numa linha vertical com nós numerados (RF-F008-07, RF-F008-09;
 * desenho A). O número e a cor de cada nó são os mesmos do marcador no mapa (RC23-18), para se
 * ligar um ao outro; a lista repete o mapa em texto, para quem não o vê, usa o teclado ou
 * quando o fundo não carrega. Cada ponto mostra o local em destaque e o tipo por baixo; não diz
 * de quem é o ponto, porque a API não o devolve (decisão de 30/11).
 * Recebe: `pontos`, já pela ordem da viagem (a API só devolve os que o utilizador pode ver).
 * Separada do mapa porque o detalhe da viagem os mostra em colunas diferentes no ecrã largo.
 */
@Component({
  selector: 'app-pontos-rota',
  template: `<ol class="pontos-rota">
    @for (ponto of pontos(); track ponto.ordem) {
      <li>
        <span class="no-ponto" [class.extremo]="ePartidaOuDestino(ponto)">{{
          ponto.ordem + 1
        }}</span>
        <span>
          <strong class="ponto-local">{{ ponto.local }}</strong>
          <span class="ponto-tipo">{{ nomeDoTipo(ponto) }}</span>
        </span>
      </li>
    }
  </ol>`,
})
export class PontosDaRotaComponent {
  /** Pontos da rota, já pela ordem da viagem. */
  readonly pontos = input<PontoDaLista[]>([]);

  protected readonly nomeDoTipo = nomeDoTipoDePonto;
  protected readonly ePartidaOuDestino = ePartidaOuDestino;
}
