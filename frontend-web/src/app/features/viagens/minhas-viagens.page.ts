import { Component, DestroyRef, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { ViagemDoCondutor } from '../../shared/models/viagem';
import { formatarHora, formatarPartida, textoLugaresDisponiveis } from '../../shared/datas';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { LinhaViagemComponent } from '../../shared/linha-viagem.component';
import { ViagemApiService } from './viagem-api.service';

/**
 * Viagens ativas do condutor (`/viagens`, UC-F002-02, RF-F002-15), paginadas pela API. A página
 * está no URL (`?pagina=2`): recarregar ou voltar atrás mantém-na. Depois de mudar de página, o
 * foco vai para o título, porque os botões da paginação saem do ecrã durante o carregamento.
 * Desenho A (W4): cada viagem mostra a hora e a origem e o destino na linha com dois nós
 * (`LinhaViagemComponent`), como na pesquisa.
 */
@Component({
  selector: 'app-minhas-viagens-page',
  imports: [RouterLink, EstadoBadgeComponent, LinhaViagemComponent],
  template: `<section class="panel">
    <p class="eyebrow">AS TUAS VIAGENS</p>
    <h1 id="titulo-minhas-viagens" tabindex="-1">Viagens ativas</h1>
    @if (aCarregar()) {
      <p role="status">A carregar as tuas viagens…</p>
    } @else if (erro()) {
      <p role="alert">{{ erro() }}</p>
      <button type="button" (click)="carregar()">Tentar novamente</button>
    } @else {
      <a class="button primary" routerLink="/viagens/nova">Criar viagem</a>
      @if (viagens().length) {
        <!-- Desenho A: a hora e a linha com dois nós, como na pesquisa; a data completa fica no
             texto ao lado (sem cabeçalhos por dia nesta lista). O título não é uma ligação:
             as ações da viagem são as três ligações de baixo. -->
        <ul class="lista-viagens">
          @for (viagem of viagens(); track viagem.id) {
            <li class="item-viagem">
              <h2 class="titulo-viagem hora-e-linha">
                <span class="hora">{{ hora(viagem) }}</span>
                <app-linha-viagem [origem]="viagem.origem" [destino]="viagem.destino" />
              </h2>
              <div class="dados-viagem">
                <p><app-estado-badge estado="Ativa" /></p>
                <p class="muted">{{ partida(viagem) }} · {{ lugares(viagem) }}</p>
                <!-- Ligações do condutor: dados da viagem, pedidos e avisos. -->
                <p class="acoes">
                  <a
                    [routerLink]="['/viagens', viagem.id, 'editar']"
                    [queryParams]="pagina() > 1 ? { pagina: pagina() } : {}"
                    [attr.aria-label]="
                      'Gerir viagem de ' + viagem.origem + ' para ' + viagem.destino
                    "
                    >Gerir viagem</a
                  ><a
                    [routerLink]="['/participacoes', viagem.id]"
                    [attr.aria-label]="
                      'Pedidos e passageiros da viagem de ' +
                      viagem.origem +
                      ' para ' +
                      viagem.destino
                    "
                    >Pedidos e passageiros</a
                  ><a
                    [routerLink]="['/avisos', viagem.id]"
                    [attr.aria-label]="
                      'Avisos da viagem de ' + viagem.origem + ' para ' + viagem.destino
                    "
                    >Avisos</a
                  >
                </p>
              </div>
            </li>
          }
        </ul>
        @if (totalPaginas() > 1) {
          <button type="button" (click)="mudarPagina(-1)" [disabled]="pagina() <= 1">
            Anterior</button
          ><span> Página {{ pagina() }} de {{ totalPaginas() }} </span
          ><button type="button" (click)="mudarPagina(1)" [disabled]="pagina() >= totalPaginas()">
            Seguinte
          </button>
        }
      } @else {
        <p class="muted">Ainda não tens viagens ativas.</p>
      }
    }
  </section>`,
})
export class MinhasViagensPage {
  private readonly api = inject(ViagemApiService);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  /** Depois de «Anterior» ou «Seguinte», o foco vai para o título quando a página chegar. */
  private focarTituloAoCarregar = false;
  readonly viagens = signal<ViagemDoCondutor[]>([]);
  readonly aCarregar = signal(false);
  readonly erro = signal('');
  /** Página atual (a partir de 1) e número de páginas, calculado com o `total` da API. */
  readonly pagina = signal(1);
  readonly totalPaginas = signal(1);

  constructor() {
    // A página vem do URL; um valor que não seja um inteiro a partir de 1 vale 1 (RC22-08).
    inject(ActivatedRoute)
      .queryParamMap.pipe(takeUntilDestroyed())
      .subscribe((parametros) => {
        const pagina = Number(parametros.get('pagina'));
        this.pagina.set(Number.isInteger(pagina) && pagina >= 1 ? pagina : 1);
        this.carregar();
      });
  }

  /** Pede a página atual de `GET /viagens/minhas`. */
  carregar() {
    if (this.aCarregar()) return;
    this.aCarregar.set(true);
    this.erro.set('');
    this.api
      .listarMinhas(this.pagina())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aCarregar.set(false)),
      )
      .subscribe({
        next: (resposta) => {
          const total = Math.max(1, Math.ceil(resposta.total / resposta.tamanho));
          // A página pedida pode já não existir (a última viagem dela foi cancelada ou concluída):
          // vai para a última que existe, em vez de mostrar uma lista vazia sem paginação.
          if (this.pagina() > total) {
            void this.router.navigate([], { queryParams: { pagina: total }, replaceUrl: true });
            return;
          }
          this.viagens.set(resposta.viagens);
          this.totalPaginas.set(total);
          if (this.focarTituloAoCarregar) {
            this.focarTituloAoCarregar = false;
            focarDepoisDeDesenhar(this.injector, 'titulo-minhas-viagens');
          }
        },
        error: (erro: ErroApi) => {
          this.focarTituloAoCarregar = false;
          this.erro.set(erro.message);
        },
      });
  }

  /** Avança (+1) ou recua (-1) uma página: muda o `?pagina=` do URL, que volta a carregar a lista. */
  mudarPagina(passo: number) {
    this.focarTituloAoCarregar = true;
    // Como nas outras páginas: não se espera pela navegação, a lista recarrega ao mudar o URL.
    void this.router.navigate([], { queryParams: { pagina: this.pagina() + passo } });
  }

  /** Data e hora de partida em Portugal («30/11/2026, 07:40»), no texto ao lado da linha. */
  partida(viagem: ViagemDoCondutor) {
    return formatarPartida(viagem.partidaEm);
  }

  /** Só a hora de partida em Portugal («07:40»), à esquerda da linha. */
  hora(viagem: ViagemDoCondutor) {
    return formatarHora(viagem.partidaEm);
  }

  /** Lugares livres do total oferecido: «1 de 1 lugar disponível», «1 de 3 lugares disponíveis». */
  lugares(viagem: ViagemDoCondutor) {
    return textoLugaresDisponiveis(viagem.lugaresDisponiveis, viagem.lugaresOferecidos);
  }
}
