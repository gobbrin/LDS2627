import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { SessaoService } from '../../core/sessao.service';
import { textoLugaresDisponiveis } from '../../shared/datas';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { PedidoEstado } from '../../shared/pedido-estado';
import { GUID } from '../../shared/validadores';
import { TempoRealService } from '../../core/tempo-real.service';
import { DetalhesViagem } from '../../shared/models/viagem';
import { ViagemApiService } from '../viagens/viagem-api.service';
import { GerirPedidosComponent } from './gerir-pedidos.component';
import { PedirParticipacaoComponent } from './pedir-participacao.component';

/**
 * Participação numa viagem (`/participacoes/:id`, F004). Carrega o detalhe da viagem e mostra:
 * - ao condutor, a gestão dos pedidos (`GerirPedidosComponent`);
 * - aos outros, o pedido de participação com simulação, ou o estado do pedido já feito e o botão
 *   para o cancelar (`PedirParticipacaoComponent`).
 * O detalhe volta a ser pedido quando o hub avisa (os lugares disponíveis mudam).
 */
@Component({
  selector: 'app-participacao-viagem-page',
  imports: [EstadoBadgeComponent, GerirPedidosComponent, PedirParticipacaoComponent, RouterLink],
  template: `<section class="panel">
    <h1>Participação na viagem</h1>
    <a [routerLink]="['/pesquisa', id]">Voltar à viagem</a>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    @if (viagem(); as v) {
      <h2>{{ v.origem }} <span aria-hidden="true">→</span> {{ v.destino }}</h2>
      <p>{{ lugares(v.lugaresDisponiveis) }} · <app-estado-badge [estado]="v.estado" /></p>
      @if (condutor()) {
        <p><a [routerLink]="['/avisos', id]">Avisos da viagem</a></p>
        <app-gerir-pedidos [viagem]="v" (alterada)="carregar()" />
      } @else {
        <app-pedir-participacao [viagem]="v" (enviado)="carregar()" />
      }
    }
  </section>`,
})
export class ParticipacaoViagemPage extends PedidoEstado {
  private readonly viagens = inject(ViagemApiService);
  private readonly sessao = inject(SessaoService);
  /** Id da viagem na rota `/participacoes/:id`. */
  readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  readonly viagem = signal<DetalhesViagem | null>(null);
  readonly lugares = textoLugaresDisponiveis;

  constructor() {
    super();
    // Um identificador mal formado nunca existe; o ApiClient recusaria o caminho.
    if (!GUID.test(this.id)) {
      this.erro.set('Viagem não encontrada.');
      return;
    }
    this.carregar();
    inject(TempoRealService)
      .alteracoes.pipe(takeUntilDestroyed(this.destruir))
      .subscribe(() =>
        this.consultarEmFundo(this.viagens.consultar(this.id), (v) => this.viagem.set(v)),
      );
  }

  /** Verdadeiro se o utilizador autenticado é o condutor da viagem aberta. */
  condutor() {
    return this.sessao.eUtilizadorAtual(this.viagem()?.condutorId);
  }

  /** Pede o detalhe da viagem (`GET /viagens/{id}`). */
  carregar() {
    this.executar(this.viagens.consultar(this.id), (viagem) => this.viagem.set(viagem));
  }
}
