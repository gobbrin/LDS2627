import { Component, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { NotificacaoPessoal, PaginaNotificacoes } from '../../shared/models/notificacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { NotificacoesApiService } from './notificacoes-api.service';
import { TempoRealService } from '../../core/tempo-real.service';

/**
 * Notificações do utilizador (F006, RF-F006-07, RF-F006-19), da mais recente para a mais antiga.
 * Cada uma liga ao que lhe diz respeito: a viagem (`viagemId`) ou, numa mensagem nova, a
 * conversa com quem a enviou (`remetenteId`). Um aviso leva ao detalhe da viagem, como o mobile.
 * Volta a pedir a lista quando o hub avisa. A página fica no URL (`?pagina=`); depois de mudar de
 * página o foco vai para o título e, depois de marcar uma como lida, para o título dela (RC26-08).
 */
@Component({
  selector: 'app-notificacoes-page',
  imports: [DataPortugalPipe, RouterLink],
  template: `<section class="panel">
    <h1 id="titulo-notificacoes" tabindex="-1">Notificações</h1>
    <p role="status">{{ tempo.estado() }}</p>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    <button type="button" (click)="carregar()" [disabled]="ocupado()">Atualizar</button
    ><button type="button" (click)="lerTodas()" [disabled]="ocupado() || !caixa()?.naoLidas">
      Marcar todas como lidas
    </button>
    @if (caixa(); as c) {
      <p>{{ c.naoLidas }} por ler</p>
      @for (n of c.itens; track n.id) {
        <article class="card">
          <h2 [id]="'notificacao-' + n.id" tabindex="-1">
            {{ n.titulo }} {{ n.lidaEm ? '' : '· Nova' }}
          </h2>
          <p>{{ n.conteudo }}</p>
          <small>{{ n.criadaEm | dataPortugal }}</small>
          <!-- Cada tipo liga ao que lhe diz respeito; abrir marca-a como lida (UC-F006-01). -->
          @if (n.tipo === 'NovaMensagem' && n.remetenteId) {
            <p>
              <a
                routerLink="/mensagens"
                [queryParams]="{ destinatario: n.remetenteId }"
                (click)="lerAoAbrir(n)"
                >Abrir conversa</a
              >
            </p>
          } @else if (n.tipo === 'PedidoRecebido' && n.viagemId) {
            <p>
              <a [routerLink]="['/participacoes', n.viagemId]" (click)="lerAoAbrir(n)"
                >Gerir pedidos</a
              >
            </p>
          } @else if (n.viagemId) {
            <!-- Um aviso também leva ao detalhe da viagem (RC25-D3): quem cancelou já não lê os
                 avisos (403); o texto fica na notificação e o detalhe só liga aos avisos quem pode. -->
            <p>
              <a [routerLink]="['/pesquisa', n.viagemId]" (click)="lerAoAbrir(n)"
                >Consultar viagem</a
              >
            </p>
          }
          @if (!n.lidaEm) {
            <button
              type="button"
              (click)="ler(n.id)"
              [disabled]="ocupado()"
              [attr.aria-label]="'Marcar como lida: ' + n.titulo"
            >
              Marcar como lida
            </button>
          }
        </article>
      } @empty {
        <p>Não existem notificações.</p>
      }
      @if (c.totalPaginas > 1) {
        <nav aria-label="Paginação das notificações">
          <button type="button" (click)="mudarPagina(-1)" [disabled]="ocupado() || pagina() <= 1">
            Anterior</button
          ><span> Página {{ pagina() }} de {{ c.totalPaginas }} </span
          ><button
            type="button"
            (click)="mudarPagina(1)"
            [disabled]="ocupado() || pagina() >= c.totalPaginas"
          >
            Seguinte
          </button>
        </nav>
      }
    }
  </section>`,
})
export class NotificacoesPage extends PedidoEstado {
  private readonly api = inject(NotificacoesApiService);
  readonly tempo = inject(TempoRealService);
  readonly caixa = signal<PaginaNotificacoes | null>(null);
  readonly pagina = signal(1);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  /** Depois de «Anterior» ou «Seguinte», o foco vai para o título quando a página chegar. */
  private focarTituloAoCarregar = false;

  constructor() {
    super();
    // A página vem do URL (`?pagina=2`, RC26-08); um valor inválido vale 1.
    inject(ActivatedRoute)
      .queryParamMap.pipe(takeUntilDestroyed())
      .subscribe((parametros) => {
        const pagina = Number(parametros.get('pagina'));
        this.pagina.set(Number.isInteger(pagina) && pagina >= 1 ? pagina : 1);
        this.carregar();
      });
    // Aviso do hub: volta a pedir a página em fundo, sem apagar um erro mostrado.
    this.tempo.alteracoes
      .pipe(takeUntilDestroyed(this.destruir))
      .subscribe(() =>
        this.consultarEmFundo(this.api.listar(this.pagina()), (caixa) => this.caixa.set(caixa)),
      );
  }

  /** Pede a página atual de `GET /notificacoes`. */
  carregar() {
    this.executar(
      this.api.listar(this.pagina()),
      (caixa) => {
        this.caixa.set(caixa);
        if (this.focarTituloAoCarregar) {
          this.focarTituloAoCarregar = false;
          focarDepoisDeDesenhar(this.injector, 'titulo-notificacoes');
        }
      },
      // Se falhar, a página não mudou: o próximo carregamento não deve mover o foco.
      () => (this.focarTituloAoCarregar = false),
    );
  }

  /** Avança (+1) ou recua (-1) uma página: muda o `?pagina=` do URL, que volta a carregar. */
  mudarPagina(passo: number) {
    this.focarTituloAoCarregar = true;
    void this.router.navigate([], { queryParams: { pagina: this.pagina() + passo } });
  }

  /**
   * Marca uma notificação como lida (`PUT /notificacoes/{id}/ler`, sem corpo) e recarrega. O
   * botão sai do ecrã: o foco passa para o título dessa notificação (RC26-08).
   */
  ler(id: string) {
    // Avisa como o hub faria: esta página relê a lista e o menu atualiza o contador.
    this.executarAcao(this.api.ler(id), () => {
      this.tempo.avisarAlteracaoLocal();
      focarDepoisDeDesenhar(this.injector, 'notificacao-' + id);
    });
  }

  /**
   * Ao abrir a ligação de uma notificação por ler, marca-a como lida (`PUT /notificacoes/{id}/ler`;
   * UC-F006-01, passo 4; RC26-01). A ligação navega na mesma e esta página vai sair, por isso o
   * pedido não fica preso ao ciclo de vida dela (não usa `executar`, que o cancelaria). No fim
   * avisa o menu, que atualiza o contador. Uma falha é ignorada: a notificação fica por ler e o
   * botão «Marcar como lida» continua disponível.
   */
  lerAoAbrir(notificacao: NotificacaoPessoal) {
    if (notificacao.lidaEm) return;
    this.api.ler(notificacao.id).subscribe({
      next: () => this.tempo.avisarAlteracaoLocal(),
      error: () => undefined,
    });
  }

  /** Marca todas como lidas (`PUT /notificacoes/ler-todas`) e recarrega. */
  lerTodas() {
    this.executarAcao(this.api.lerTodas(), () => this.tempo.avisarAlteracaoLocal());
  }
}
