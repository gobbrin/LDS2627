import { Location } from '@angular/common';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Params, RouterLink } from '@angular/router';
import { finalize, Subscription } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { SessaoService } from '../../core/sessao.service';
import {
  formatarDistancia,
  formatarDuracao,
  formatarPartida,
  textoLugaresDisponiveis,
  textoPontosAdicionais,
} from '../../shared/datas';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { PassageiroAceite } from '../../shared/models/participacao';
import { RotaDaViagem } from '../../shared/models/rota';
import { GUID } from '../../shared/validadores';
import { TempoRealService } from '../../core/tempo-real.service';
import { ParticipacoesApiService } from '../participacoes/participacoes-api.service';
import { MapaComponent } from '../../shared/mapa.component';
import { PontoDaLista, PontosDaRotaComponent } from '../../shared/pontos-da-rota.component';
import { DetalhesViagem } from '../../shared/models/viagem';
import { ViagemApiService } from '../viagens/viagem-api.service';
import { textoClassificacao } from '../../shared/classificacao';
import { motivoSemPedidos, podeCancelar } from '../participacoes/pode-cancelar';
import { AvaliarParticipanteComponent } from '../historico/avaliar-participante.component';
import { PesquisaApi } from './pesquisa-api';

/**
 * Detalhe de uma viagem (F003 e F008): dados públicos do condutor, lugares, distância, duração,
 * custo indicativo e a rota no mapa. A rota carrega à parte: se o serviço de mapas falhar, o
 * resto do detalhe continua visível e a falha é comunicada.
 * Ao condutor e aos passageiros aceites mostra também os passageiros aceites, com os pontos de
 * cada um (RF-F003-07, P-13); a quem não participa não se pedem e a secção não aparece. A quem
 * tem um pedido mostra o estado dele (`minhaParticipacao`).
 * O detalhe volta a ser pedido quando o hub avisa de uma alteração (F006); a rota também, mas em
 * fundo: o mapa só muda quando a resposta chega (RC26-15).
 * «Voltar à pesquisa» repõe os filtros e a página de onde se veio (RC23-10): a pesquisa manda-os
 * no estado da navegação.
 * Desenho A (W3): cabeçalho com os factos (uma só distância e duração), faixa com o estado do
 * pedido, mapa à direita no ecrã largo e a lista dos pontos à esquerda; «Contactar condutor» é a
 * ação principal.
 */
@Component({
  selector: 'app-detalhe-viagem-page',
  imports: [
    AvaliarParticipanteComponent,
    EstadoBadgeComponent,
    RouterLink,
    MapaComponent,
    PontosDaRotaComponent,
  ],
  /*
   * Desenho A (W3). A ordem do HTML é a de leitura e a do Tab, e é a do ecrã estreito: cabeçalho,
   * estado do pedido, mapa, pontos da rota e o resto (decisão 9). No ecrã largo o CSS
   * (`.detalhe` em styles.css) põe o mapa numa coluna à direita, fixo ao percorrer, sem mudar a
   * ordem. O bloco do mapa nunca é recriado quando o detalhe ou a rota são relidos em fundo: os
   * `@if` só mudam de ramo quando muda o estado da rota (RC26-15, 58-M3).
   */
  template: `<section class="detalhe-pagina">
    <a routerLink="/pesquisa" [queryParams]="voltarPesquisa">Voltar à pesquisa</a>
    @if (aCarregar()) {
      <p role="status">A carregar a viagem…</p>
    } @else if (erro()) {
      <p class="notice error" role="alert">{{ erro() }}</p>
      <button type="button" (click)="carregar()">Tentar novamente</button>
    } @else if (viagem(); as v) {
      <div class="detalhe">
        <!-- Cabeçalho (RF-F003-06): partida e estado, locais, condutor, factos e custo. -->
        <section class="cartao detalhe-cabeca">
          <p class="sub">{{ partida(v) }} · <app-estado-badge [estado]="v.estado" /></p>
          <h1>{{ v.origem }} <span aria-hidden="true">→</span> {{ v.destino }}</h1>
          <p class="sub">
            Condutor:
            @if (v.condutor; as condutor) {
              <a [routerLink]="['/utilizadores', v.condutorId]">{{ condutor.nome }}</a>
              ·
              {{ classificacao(condutor) }}
            } @else {
              indisponível
            }
          </p>
          <!-- Uma só distância e duração (decisão 7): ver medidas(). -->
          <div class="factos">
            @if (aCarregarRota()) {
              <!-- A rota ainda vem a caminho: «…» em vez de um valor que ia mudar a seguir. -->
              <div>
                <strong>…</strong>
                <span>distância</span>
              </div>
              <div>
                <strong>…</strong>
                <span>duração aproximada</span>
              </div>
            } @else if (medidas(); as m) {
              @if (m.distanciaKm !== null) {
                <div>
                  <strong>{{ distancia(m.distanciaKm) }}</strong>
                  <span>distância</span>
                </div>
              }
              @if (m.duracaoMinutos !== null) {
                <div>
                  <strong>{{ duracao(m.duracaoMinutos) }}</strong>
                  <span>duração aproximada</span>
                </div>
              }
            } @else {
              <p class="sem-medidas">Distância e duração indisponíveis.</p>
            }
            @if (v.estimativaCusto; as custo) {
              <div>
                <strong>{{ dinheiro(custo.custoPorParticipante, custo.moeda) }}</strong>
                <span>por participante</span>
              </div>
            }
          </div>
          <p class="muted">
            {{ lugares(v.lugaresDisponiveis) }} · {{ pontos(v.pontosAdicionais) }}
          </p>
          <!-- Custo indicativo (RF-F008-10, RF-F008-11): os textos de sempre, por baixo dos factos. -->
          @if (v.estimativaCusto; as custo) {
            <p class="muted">
              Custo indicativo: {{ dinheiro(custo.custoPorParticipante, custo.moeda) }} por
              participante ({{ custo.totalParticipantes }} participantes); total
              {{ dinheiro(custo.custoTotalEstimado, custo.moeda) }}.
            </p>
            <p class="muted">
              Valor indicativo para dividir despesas: não é um preço nem um pagamento.
            </p>
          } @else {
            <p class="muted">
              Custo indicativo:
              {{ v.estimativaIndisponivelMotivo || 'Estimativa de custo indisponível.' }}
            </p>
          }
        </section>

        <!-- Estado do pedido do próprio, que vem no detalhe (minhaParticipacao, RF-F004-06). -->
        @if (!condutor(v)) {
          @if (v.minhaParticipacao; as meu) {
            <p
              class="faixa"
              [class.faixa-aceite]="meu.estado === 'Aceite'"
              [class.faixa-pendente]="meu.estado !== 'Aceite'"
            >
              O teu pedido nesta viagem está {{ meu.estado === 'Aceite' ? 'aceite' : 'pendente' }}.
            </p>
          }
        }

        <!-- Mapa (RF-F008-03): à direita no ecrã largo; a seguir ao estado do pedido no estreito. -->
        <div class="detalhe-mapa">
          @if (aCarregarRota()) {
            <p class="cartao" role="status">A carregar a rota…</p>
          } @else if (erroRota()) {
            <!-- Sem o serviço de mapas: a partida e o destino do detalhe, por cima do erro (8d). -->
            <section class="cartao">
              <h2>Rota</h2>
              <app-pontos-rota [pontos]="extremos()" />
              <p class="notice error" role="alert">{{ erroRota() }}</p>
              <button type="button" (click)="carregarRota()">Tentar carregar a rota</button>
            </section>
          } @else if (rota(); as r) {
            <app-mapa
              [pontos]="r.pontosOrdenados"
              [geometria]="r.geometria"
              [aproximada]="r.geometriaAproximada"
            />
          }
        </div>

        <!-- Os pontos da rota em linha numerada, com os números do mapa (RF-F008-07). -->
        @if (rota(); as r) {
          <section class="cartao detalhe-pontos">
            <h2>Rota</h2>
            <app-pontos-rota [pontos]="r.pontosOrdenados" />
          </section>
        }

        <div class="detalhe-resto">
          @if (passageiros(); as lista) {
            <section class="cartao">
              <h2>Passageiros aceites</h2>
              <ul>
                @for (p of lista; track p.passageiroId) {
                  <li>
                    <a [routerLink]="['/utilizadores', p.passageiroId]">{{ p.nome }}</a> ·
                    {{ p.recolha || v.origem }} <span aria-hidden="true">→</span>
                    {{ p.destino || v.destino }}
                  </li>
                } @empty {
                  <li>Ainda não há passageiros aceites.</li>
                }
              </ul>
            </section>
          }

          <!-- Ligações para a participação (F004) e a comunicação (F005), conforme o papel. -->
          <section class="cartao">
            <h2>Participação e comunicação</h2>
            @if (condutor(v)) {
              <p><a [routerLink]="['/participacoes', id]">Gerir pedidos e passageiros</a></p>
            } @else if (v.minhaParticipacao; as meu) {
              <p>
                @if (cancelavel(meu.estado, v.partidaEm)) {
                  <a [routerLink]="['/participacoes', id]">Cancelar o pedido nesta viagem</a> ·
                }
                <a routerLink="/participacoes">Os meus pedidos</a>
              </p>
            } @else if (semPedidos(v); as motivo) {
              <!-- RC24-11: viagem que não aceita pedidos diz porquê, em vez de oferecer o pedido. -->
              <p>{{ motivo }}</p>
            } @else {
              <div class="acoes">
                <a class="button primary" [routerLink]="['/participacoes', id]"
                  >Pedir participação</a
                >
              </div>
            }
            <!-- «Contactar condutor» só é a ação principal quando não há «Pedir participação» acima. -->
            <div class="acoes">
              @if (!condutor(v)) {
                <a
                  class="button"
                  [class.primary]="v.minhaParticipacao || semPedidos(v)"
                  routerLink="/mensagens"
                  [queryParams]="{ destinatario: v.condutorId }"
                  >Contactar condutor</a
                >
              }
              <!-- Os avisos só são visíveis a quem participa: o condutor e os aceites (RF-F005-06). -->
              @if (passageiros()) {
                <a class="button" [routerLink]="['/avisos', id]">Avisos da viagem</a>
              }
            </div>
            <!-- UC-F003-02 passo 6: numa viagem concluída, quem participou avalia daqui (RC27-10). -->
            @if (podeAvaliar(v)) {
              @if (aAvaliar()) {
                <app-avaliar-participante
                  [viagem]="v"
                  [comoCondutor]="condutor(v)"
                  (fechar)="aAvaliar.set(false)"
                />
              } @else {
                <button type="button" (click)="aAvaliar.set(true)">Avaliar participantes</button>
              }
            }
          </section>
        </div>
      </div>
    }
  </section>`,
})
export class DetalhePage {
  private readonly api = inject(PesquisaApi);
  private readonly viagens = inject(ViagemApiService);
  private readonly participacoes = inject(ParticipacoesApiService);
  private readonly sessao = inject(SessaoService);
  private readonly destroyRef = inject(DestroyRef);
  readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  /**
   * Filtros e página da pesquisa de onde se veio, guardados no estado da navegação (o histórico do
   * browser mantém-no ao recarregar). Vindo de outro sítio, `/pesquisa` abre vazia.
   */
  readonly voltarPesquisa: Params =
    (inject(Location).getState() as { pesquisa?: Params } | null)?.pesquisa ?? {};
  /** Pedido da rota em fundo ainda por responder; um aviso novo do hub substitui-o. */
  private rotaEmFundo?: Subscription;

  readonly viagem = signal<DetalhesViagem | null>(null);
  readonly aCarregar = signal(false);
  readonly erro = signal('');
  readonly rota = signal<RotaDaViagem | null>(null);
  readonly aCarregarRota = signal(false);
  readonly erroRota = signal('');
  /** Passageiros aceites; `null` quando a API não os mostra a este utilizador (403). */
  readonly passageiros = signal<PassageiroAceite[] | null>(null);

  // Carrega o detalhe da viagem e volta a consultá-lo em segundo plano quando chegam alterações pelo serviço de tempo real.
  constructor() {
    this.carregar();
    inject(TempoRealService)
      .alteracoes.pipe(takeUntilDestroyed())
      .subscribe(() => this.atualizarEmFundo());
  }

  /** Verdadeiro se o utilizador autenticado é o condutor da viagem. */
  condutor(viagem: DetalhesViagem) {
    return this.sessao.eUtilizadorAtual(viagem.condutorId);
  }

  /** Verdadeiro se o pedido do próprio ainda se pode cancelar (RF-F004-15, RF-F004-16). */
  readonly cancelavel = podeCancelar;
  /** Motivo por que a viagem não aceita pedidos; vazio se aceita (RC24-11). */
  readonly semPedidos = motivoSemPedidos;
  /** Verdadeiro com o formulário de avaliação aberto (RC27-10). */
  readonly aAvaliar = signal(false);

  /**
   * Numa viagem concluída, avaliam o condutor e os passageiros aceites (RF-F007-01), como no
   * histórico e no mobile.
   */
  podeAvaliar(viagem: DetalhesViagem) {
    const participou = this.condutor(viagem) || viagem.minhaParticipacao?.estado === 'Aceite';
    return viagem.estado === 'Concluida' && participou;
  }

  /** Carrega o detalhe e, se correr bem, a rota. */
  carregar() {
    // Um identificador mal formado nunca existe; o ApiClient recusaria o caminho.
    if (!GUID.test(this.id)) {
      this.erro.set('Viagem não encontrada.');
      return;
    }
    if (this.aCarregar()) return;
    this.aCarregar.set(true);
    this.erro.set('');
    this.viagens
      .consultar(this.id)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aCarregar.set(false)),
      )
      .subscribe({
        next: (viagem) => {
          this.viagem.set(viagem);
          this.carregarRota();
          this.carregarPassageiros(viagem);
        },
        error: (erro: ErroApi) => this.erro.set(erro.message),
      });
  }

  /** Carrega a rota; uma falha (por exemplo 502/503 do serviço de mapas) só afeta esta parte. */
  carregarRota() {
    if (this.aCarregarRota()) return;
    // Uma resposta atrasada do pedido em fundo não pode substituir a deste carregamento.
    this.rotaEmFundo?.unsubscribe();
    this.aCarregarRota.set(true);
    this.erroRota.set('');
    this.api
      .rota(this.id)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aCarregarRota.set(false)),
      )
      .subscribe({
        next: (rota) => this.rota.set(rota),
        error: (erro: ErroApi) => {
          this.rota.set(null);
          this.erroRota.set(`A rota está indisponível: ${erro.message}`);
        },
      });
  }

  /**
   * Passageiros aceites (`GET /viagens/{id}/passageiros`). Só o condutor e quem tem o pedido
   * aceite os veem (P-13): aos outros nem se pede (a API responderia 403) e a secção fica
   * escondida, sem mensagem (AT-WEB-F003-08). O pedido do próprio vem em `minhaParticipacao`.
   */
  private carregarPassageiros(viagem: DetalhesViagem) {
    const participa = this.condutor(viagem) || viagem.minhaParticipacao?.estado === 'Aceite';
    if (!participa) {
      this.passageiros.set(null);
      return;
    }
    this.participacoes
      .passageiros(this.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (lista) => this.passageiros.set(lista),
        error: () => this.passageiros.set(null),
      });
  }

  /**
   * Aviso do hub: volta a pedir o detalhe, a rota e os passageiros. A rota também, porque um
   * pedido aceite acrescenta paragens ao mapa (RF-F008-03). Os passageiros esperam pelo detalhe
   * novo: é ele que diz se o pedido do próprio passou a aceite.
   */
  private atualizarEmFundo() {
    if (!this.viagem()) return;
    this.viagens
      .consultar(this.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (viagem) => {
          this.viagem.set(viagem);
          this.carregarPassageiros(viagem);
        },
        error: () => undefined,
      });
    this.atualizarRotaEmFundo();
  }

  /**
   * Volta a pedir a rota sem mostrar «A carregar a rota…» (RC26-15): o mapa fica como está (com o
   * zoom do utilizador) até chegar a rota nova, e uma falha mantém a rota que se via. Se a rota
   * ainda não tinha carregado (erro à vista), faz o carregamento normal. Dois avisos seguidos não
   * sobrepõem pedidos: o segundo cancela o primeiro.
   */
  private atualizarRotaEmFundo() {
    if (!this.rota()) {
      this.carregarRota();
      return;
    }
    this.rotaEmFundo?.unsubscribe();
    this.rotaEmFundo = this.api
      .rota(this.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (rota) => this.rota.set(rota), error: () => undefined });
  }

  readonly classificacao = textoClassificacao;
  readonly pontos = textoPontosAdicionais;
  readonly lugares = textoLugaresDisponiveis;

  /**
   * Valor do custo indicativo em português de Portugal, por exemplo «5,00 €» (RF-F008-10), igual
   * ao da gestão da viagem. Recebe o valor e a moeda da API (`EUR`).
   */
  dinheiro(valor: number, moeda: string) {
    return valor.toLocaleString('pt-PT', { style: 'currency', currency: moeda });
  }

  partida(viagem: DetalhesViagem) {
    return formatarPartida(viagem.partidaEm);
  }

  readonly distancia = formatarDistancia;
  readonly duracao = formatarDuracao;

  /**
   * A distância e a duração a mostrar, uma só de cada (decisão 7 do desenho A, RF-F008-03): as da
   * rota quando ela carregou (incluem as paragens que o utilizador vê); senão as da viagem.
   * Devolve `null` quando não há nenhuma das duas (o modelo diz «Distância e duração
   * indisponíveis.»). Enquanto a rota carrega, o modelo nem chega a usar este valor.
   */
  readonly medidas = computed<Medidas | null>(() => {
    const rota = this.rota();
    if (rota) {
      return { distanciaKm: rota.distanciaTotalKm, duracaoMinutos: rota.duracaoTotalMinutos };
    }
    const viagem = this.viagem();
    if (!viagem || (viagem.distanciaKm === null && viagem.duracaoMinutos === null)) return null;
    return { distanciaKm: viagem.distanciaKm, duracaoMinutos: viagem.duracaoMinutos };
  });

  /**
   * A partida e o destino da viagem, para a linha que se mostra quando a rota falha (decisão 8d
   * do desenho A): sem o serviço de mapas não há coordenadas nem paragens, mas a origem e o
   * destino vêm no detalhe. Devolve dois pontos com os tipos da API («Partida» e «Destino»).
   */
  readonly extremos = computed<PontoDaLista[]>(() => {
    const viagem = this.viagem();
    if (!viagem) return [];
    return [
      { ordem: 0, tipo: 'Origem', local: viagem.origem },
      { ordem: 1, tipo: 'DestinoViagem', local: viagem.destino },
    ];
  });
}

/** Distância (km) e duração (minutos) mostradas nos factos do detalhe; cada uma pode faltar. */
interface Medidas {
  distanciaKm: number | null;
  duracaoMinutos: number | null;
}
