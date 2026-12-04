import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { formatarHora } from '../../shared/datas';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { LinhaViagemComponent } from '../../shared/linha-viagem.component';
import { PaginaPedidos, PedidoHistorico } from '../../shared/models/participacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { TempoRealService } from '../../core/tempo-real.service';
import { ParticipacoesApiService, TAMANHO_PAGINA_PEDIDOS } from './participacoes-api.service';
import { podeCancelar } from './pode-cancelar';

/**
 * «Os meus pedidos» (`/participacoes`, F004, RF-F004-14): os pedidos do próprio, paginados, com
 * cancelamento enquanto estão pendentes, ou aceites antes da partida (RF-F004-15, RF-F004-16;
 * regra em `pode-cancelar.ts`). Cada pedido mostra os pontos indicados; depois de cancelar aparece
 * «Pedido cancelado.»; sem pedidos, liga à pesquisa (UC-F004-06, RC24-10). Volta a pedir a
 * lista quando o hub avisa de uma alteração (F006), por exemplo quando o condutor aceita um pedido.
 * Desenho A (W4): cada pedido mostra a hora e a origem e o destino na linha com dois nós
 * (`LinhaViagemComponent`); o estado vai num distintivo e os rejeitados ou cancelados a cinzento.
 */
@Component({
  selector: 'app-meus-pedidos-page',
  imports: [DataPortugalPipe, EstadoBadgeComponent, LinhaViagemComponent, RouterLink],
  template: `<section class="panel">
    <h1>Os meus pedidos</h1>
    <button type="button" (click)="carregar()" [disabled]="ocupado()">Atualizar</button>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    <!-- Região sempre presente: a confirmação do cancelamento é anunciada (RC24-10). -->
    <p role="status">{{ aviso() }}</p>
    @if (meus().length) {
      <!-- Desenho A: a hora e a linha com dois nós, como na pesquisa; a data completa fica no
           texto ao lado (sem cabeçalhos por dia nesta lista). -->
      <ul class="lista-viagens">
        @for (p of meus(); track p.id) {
          <li class="item-viagem" [class.pedido-fechado]="fechado(p.estado)">
            <h2 class="titulo-viagem">
              <a class="hora-e-linha" [routerLink]="['/pesquisa', p.viagemId]">
                <span class="hora">{{ hora(p.partidaEm) }}</span>
                <app-linha-viagem [origem]="p.origem" [destino]="p.destino" />
              </a>
            </h2>
            <div class="dados-viagem">
              <p>
                <app-estado-badge [estado]="p.estado" /> · partida {{ p.partidaEm | dataPortugal }}
              </p>
              <!-- UC-F004-06: os pontos indicados no pedido; em branco seguem a viagem (P-20). -->
              <p class="muted">
                Recolha: {{ p.pontoRecolha || p.origem }} · Destino:
                {{ p.pontoDestino || p.destino }}
              </p>
              @if (cancelavel(p.estado, p.partidaEm)) {
                <!-- O nome acessível começa pelo texto visível (WCAG 2.5.3, RC24-12). -->
                <button
                  type="button"
                  (click)="cancelar(p)"
                  [disabled]="ocupado()"
                  [attr.aria-label]="'Cancelar pedido de ' + p.origem + ' para ' + p.destino"
                >
                  Cancelar pedido
                </button>
              }
            </div>
          </li>
        }
      </ul>
    } @else {
      <!-- UC-F004-06 A1: sem pedidos, leva à pesquisa. -->
      <p>Não existem pedidos. <a routerLink="/pesquisa">Pesquisar viagens</a></p>
    }
    @if (totalPaginas() > 1) {
      <nav aria-label="Paginação dos pedidos">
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
  </section>`,
})
export class MeusPedidosPage extends PedidoEstado {
  private readonly api = inject(ParticipacoesApiService);
  readonly meus = signal<PedidoHistorico[]>([]);
  readonly pagina = signal(1);
  readonly totalPaginas = signal(1);
  /**
   * Regra única de cancelar (RF-F004-15, RF-F004-16, P-03): pendente sempre; aceite só antes da
   * partida. Um aceite numa viagem que já partiu (ou concluída) não mostra o botão.
   */
  readonly cancelavel = podeCancelar;
  /** Hora de partida em Portugal («07:40»), à esquerda da linha; a data completa vai no texto. */
  readonly hora = formatarHora;

  /**
   * Pedido que já não conta para a viagem: rejeitado ou cancelado. Na lista, a linha e os locais
   * ficam a cinzento (desenho A); o estado continua escrito no distintivo.
   * Recebe: o estado do pedido. Devolve: verdadeiro para «Rejeitada» ou «Cancelada».
   */
  fechado(estado: string) {
    return estado === 'Rejeitada' || estado === 'Cancelada';
  }

  // Carrega os pedidos do passageiro e atualiza a lista em segundo plano quando chega um evento de alteração (RF-F006-09).
  constructor() {
    super();
    this.carregar();
    inject(TempoRealService)
      .alteracoes.pipe(takeUntilDestroyed(this.destruir))
      .subscribe(() => this.recarregarEmFundo());
  }

  /** Pede a página atual dos meus pedidos (`GET /historico`, só a lista dos pedidos efetuados). */
  carregar() {
    this.executar(this.api.meusPedidos(this.pagina()), (resposta) => this.mostrar(resposta));
  }

  /**
   * Aviso do hub ou 409 ao cancelar: volta a pedir a lista sem apagar o erro nem ligar o
   * «ocupado».
   */
  private recarregarEmFundo() {
    this.consultarEmFundo(this.api.meusPedidos(this.pagina()), (resposta) =>
      this.mostrar(resposta),
    );
  }

  /** Avança (+1) ou recua (-1) uma página. */
  mudarPagina(passo: number) {
    this.pagina.update((p) => p + passo);
    this.carregar();
  }

  /**
   * Cancela um pedido pendente (RF-F004-15) ou uma participação aceite (RF-F004-16), depois de
   * confirmação. Um 409 diz que o estado mudou entretanto (por exemplo a viagem já partiu): a
   * lista é relida em fundo, para o cartão deixar de mostrar «Cancelar pedido», e a mensagem de
   * erro da API fica à vista (O3).
   */
  cancelar(pedido: PedidoHistorico) {
    const texto = `Confirmas que pretendes cancelar o pedido de ${pedido.origem} para ${pedido.destino}?`;
    if (!confirm(texto)) return;
    this.aviso.set('');
    this.executarAcao(
      this.api.decidir(pedido.id, 'cancelar'),
      () => {
        this.aviso.set('Pedido cancelado.');
        this.carregar();
      },
      (erro) => {
        if (erro.status === 409) this.recarregarEmFundo();
      },
    );
  }

  /** Guarda a lista e calcula o número de páginas pelo total da API. */
  private mostrar(resposta: PaginaPedidos) {
    this.meus.set(resposta.pedidosEfetuados);
    const total = resposta.totais.pedidosEfetuados;
    this.totalPaginas.set(Math.max(1, Math.ceil(total / TAMANHO_PAGINA_PEDIDOS)));
  }
}
