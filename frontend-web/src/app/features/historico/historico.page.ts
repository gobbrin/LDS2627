import { Component, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { formatarHora } from '../../shared/datas';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { LinhaViagemComponent } from '../../shared/linha-viagem.component';
import { HistoricoResultado, ViagemHistorico } from '../../shared/models/historico';
import { PedidoEstado } from '../../shared/pedido-estado';
import { AvaliarParticipanteComponent } from './avaliar-participante.component';
import { HistoricoApiService, TAMANHO_PAGINA_HISTORICO } from './historico-api.service';

/** Viagem escolhida para avaliar e o papel do próprio nela. */
interface ViagemAAvaliar {
  viagem: ViagemHistorico;
  comoCondutor: boolean;
}

/**
 * Histórico pessoal (F009, RF-F009-01): seis listas, todas com a mesma página e tamanho; o
 * número de páginas é o da lista mais comprida (`totais`). Numa viagem concluída, «Avaliar
 * participantes» abre o `AvaliarParticipanteComponent` (F007), que recebe o foco; «Fechar»
 * esconde-o e devolve o foco ao título (RC27-06).
 * A página fica no URL (`?pagina=2`); depois de mudar de página o foco vai para o título; até a
 * primeira resposta chegar aparece «A carregar o histórico…» (RC27-09). As viagens como
 * passageiro identificam-se pela participação: a mesma viagem pode aparecer duas vezes (RC27-08).
 * Desenho A (W4): as viagens como condutor e como passageiro mostram a hora e a origem e o
 * destino na linha com dois nós (`LinhaViagemComponent`); as outras quatro listas (pedidos,
 * notificações, avisos) continuam em texto, porque a data delas é a do registo e não a da partida.
 */
@Component({
  selector: 'app-historico-page',
  imports: [
    AvaliarParticipanteComponent,
    DataPortugalPipe,
    EstadoBadgeComponent,
    LinhaViagemComponent,
    RouterLink,
  ],
  template: `<section class="panel">
    <h1 id="titulo-historico" tabindex="-1">Histórico e avaliações</h1>
    <button type="button" (click)="carregar()" [disabled]="ocupado()">Atualizar histórico</button>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }

    <!-- Uma só viagem de cada vez; o «track» cria o formulário de novo ao trocar de viagem. -->
    @for (a of aAvaliar(); track a.viagem.id) {
      <app-avaliar-participante
        [viagem]="a.viagem"
        [comoCondutor]="a.comoCondutor"
        (fechar)="fecharAvaliacao()"
      />
    }

    @if (!historico() && !erro()) {
      <p role="status">A carregar o histórico…</p>
    }
    @if (historico(); as h) {
      <!-- Desenho A: as duas listas de viagens mostram a hora e a linha com dois nós, como na
           pesquisa; a data completa fica no texto ao lado (sem cabeçalhos por dia). -->
      <h2>Viagens como condutor</h2>
      @if (h.viagensComoCondutor.length) {
        <ul class="lista-viagens">
          @for (v of h.viagensComoCondutor; track v.id) {
            <li class="item-viagem">
              <h3 class="titulo-viagem">
                <a class="hora-e-linha" [routerLink]="['/pesquisa', v.id]">
                  <span class="hora">{{ hora(v.partidaEm) }}</span>
                  <app-linha-viagem [origem]="v.origem" [destino]="v.destino" />
                </a>
              </h3>
              <div class="dados-viagem">
                <p>{{ v.partidaEm | dataPortugal }} · <app-estado-badge [estado]="v.estado" /></p>
                @if (v.estado === 'Concluida') {
                  <button type="button" (click)="prepararAvaliacao(v, true)" [disabled]="ocupado()">
                    Avaliar participantes
                  </button>
                }
              </div>
            </li>
          }
        </ul>
      } @else {
        <p>{{ textoVazio('Sem viagens.') }}</p>
      }

      <h2>Viagens como passageiro</h2>
      @if (h.viagensComoPassageiro.length) {
        <ul class="lista-viagens">
          @for (v of h.viagensComoPassageiro; track v.participacaoId ?? v.id) {
            <li class="item-viagem">
              <h3 class="titulo-viagem">
                <a class="hora-e-linha" [routerLink]="['/pesquisa', v.id]">
                  <span class="hora">{{ hora(v.partidaEm) }}</span>
                  <app-linha-viagem [origem]="v.origem" [destino]="v.destino" />
                </a>
              </h3>
              <div class="dados-viagem">
                <p>
                  {{ v.partidaEm | dataPortugal }} · <app-estado-badge [estado]="v.estado" /> ·
                  participação {{ v.estadoParticipacao }}
                </p>
                @if (v.estado === 'Concluida' && v.estadoParticipacao === 'Aceite') {
                  <button
                    type="button"
                    (click)="prepararAvaliacao(v, false)"
                    [disabled]="ocupado()"
                  >
                    Avaliar participantes
                  </button>
                }
              </div>
            </li>
          }
        </ul>
      } @else {
        <p>{{ textoVazio('Sem viagens.') }}</p>
      }

      <h2>Pedidos efetuados</h2>
      @for (p of h.pedidosEfetuados; track p.id) {
        <p>
          {{ p.origem }} <span aria-hidden="true">→</span> {{ p.destino }} · {{ p.estado }} ·
          {{ p.criadoEm | dataPortugal }}
        </p>
      } @empty {
        <p>{{ textoVazio('Sem registos.') }}</p>
      }

      <h2>Pedidos recebidos</h2>
      @for (p of h.pedidosRecebidos; track p.id) {
        <p>
          {{ p.origem }} <span aria-hidden="true">→</span> {{ p.destino }} · {{ p.estado }} ·
          {{ p.criadoEm | dataPortugal }}
        </p>
      } @empty {
        <p>{{ textoVazio('Sem registos.') }}</p>
      }

      <h2>Notificações</h2>
      @for (n of h.notificacoes; track n.id) {
        <p>{{ n.titulo }}: {{ n.conteudo }} · {{ n.criadaEm | dataPortugal }}</p>
      } @empty {
        <p>{{ textoVazio('Sem registos.') }}</p>
      }

      <h2>Avisos</h2>
      @for (a of h.avisos; track a.id) {
        <p>{{ a.conteudo }} · {{ a.criadoEm | dataPortugal }}</p>
      } @empty {
        <p>{{ textoVazio('Sem registos.') }}</p>
      }

      @if (totalPaginas() > 1) {
        <nav aria-label="Paginação do histórico">
          <button type="button" (click)="mudarPagina(-1)" [disabled]="ocupado() || pagina() <= 1">
            Anterior</button
          ><span> Página {{ pagina() }} de {{ totalPaginas() }} </span
          ><button
            type="button"
            (click)="mudarPagina(1)"
            [disabled]="ocupado() || pagina() >= totalPaginas()"
          >
            Seguinte
          </button>
        </nav>
      }
    }
  </section>`,
})
export class HistoricoPage extends PedidoEstado {
  private readonly api = inject(HistoricoApiService);

  readonly historico = signal<HistoricoResultado | null>(null);
  readonly pagina = signal(1);
  readonly totalPaginas = signal(1);
  /** Viagem escolhida para avaliar (lista com 0 ou 1 elemento). */
  readonly aAvaliar = signal<ViagemAAvaliar[]>([]);
  /** Hora de partida em Portugal («07:40»), à esquerda da linha; a data completa vai no texto. */
  readonly hora = formatarHora;
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  /** Depois de «Anterior» ou «Seguinte», o foco vai para o título quando a página chegar. */
  private focarTituloAoCarregar = false;

  constructor() {
    super();
    // A página vem do URL (RC27-09); um valor que não seja um inteiro a partir de 1 vale 1.
    inject(ActivatedRoute)
      .queryParamMap.pipe(takeUntilDestroyed())
      .subscribe((parametros) => {
        const pagina = Number(parametros.get('pagina'));
        this.pagina.set(Number.isInteger(pagina) && pagina >= 1 ? pagina : 1);
        this.carregar();
      });
  }

  /** Pede a página atual do histórico. */
  carregar() {
    const sucesso = (historico: HistoricoResultado) => {
      this.historico.set(historico);
      // A página serve as seis listas: há tantas páginas quantas as da lista mais comprida.
      // `Object.values` de uma interface devolve `any[]`; todos os totais são números.
      const maior = Math.max(...(Object.values(historico.totais) as number[]));
      this.totalPaginas.set(Math.max(1, Math.ceil(maior / TAMANHO_PAGINA_HISTORICO)));
      if (this.focarTituloAoCarregar) {
        this.focarTituloAoCarregar = false;
        focarDepoisDeDesenhar(this.injector, 'titulo-historico');
      }
    };
    // Se falhar, a página não mudou: o próximo carregamento não deve mover o foco.
    this.executar(this.api.pagina(this.pagina()), sucesso, () => {
      this.focarTituloAoCarregar = false;
    });
  }

  /** Avança (+1) ou recua (-1) uma página: muda o `?pagina=` do URL, que volta a carregar. */
  mudarPagina(passo: number) {
    this.focarTituloAoCarregar = true;
    void this.router.navigate([], { queryParams: { pagina: this.pagina() + passo } });
  }

  /** Esconde o formulário de avaliação e devolve o foco ao título da página (RC27-06). */
  fecharAvaliacao() {
    this.aAvaliar.set([]);
    focarDepoisDeDesenhar(this.injector, 'titulo-historico');
  }

  /**
   * Texto de uma lista vazia. A mesma página serve as seis listas: na 1.ª página, vazia quer dizer
   * que não há nada; nas seguintes, quer só dizer que esta lista já acabou (RC27-D2).
   * Recebe: o texto da 1.ª página. Devolve esse texto ou «Sem mais registos nesta página.».
   */
  textoVazio(textoPrimeiraPagina: string) {
    const paginaMostrada = this.historico()?.pagina ?? 1;
    return paginaMostrada > 1 ? 'Sem mais registos nesta página.' : textoPrimeiraPagina;
  }

  /** Abre o formulário de avaliação para uma viagem concluída (RF-F007-01). */
  prepararAvaliacao(viagem: ViagemHistorico, comoCondutor: boolean) {
    this.aAvaliar.set([{ viagem, comoCondutor }]);
  }
}
