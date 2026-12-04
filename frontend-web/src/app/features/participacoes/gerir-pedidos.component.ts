import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ErroApi } from '../../core/erro-api';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import {
  AcaoParticipacao,
  PassageiroAceite,
  PedidoPendente,
  SimulacaoPedido,
} from '../../shared/models/participacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { TempoRealService } from '../../core/tempo-real.service';
import { MapaComponent } from '../../shared/mapa.component';
import { PontosDaRotaComponent } from '../../shared/pontos-da-rota.component';
import { DetalhesViagem } from '../../shared/models/viagem';
import { ParticipacoesApiService } from './participacoes-api.service';
import { resumoImpacto } from './resumo-impacto';

/** Aviso quando a simulação falha (RF-F004-09): o mesmo texto do mobile. */
export const SIMULACAO_FALHOU = 'Não foi possível simular; podes decidir na mesma.';

/**
 * Gestão dos pedidos pelo condutor (F004, RF-F004-08, 09, 10, 12).
 * Recebe: a viagem aberta. Emite `alterada` depois de aceitar ou rejeitar (os lugares mudam).
 * Lista os pedidos pendentes e os passageiros aceites. Um pedido só se aceita depois de tentar
 * simular esse pedido (rota simulada no mapa). Se a simulação falhar (por exemplo, com os mapas
 * em baixo), aparece um aviso e o condutor pode decidir na mesma: aceitar não depende dos mapas
 * (contrato da I112; a mesma regra do mobile). Uma falha que diz que o pedido ou a viagem já
 * mudaram (409 ou 404: pedido cancelado, sem lugares, viagem não ativa) não deixa decidir na
 * mesma: as listas voltam a ser pedidas (RC24-14). O mesmo depois de um 409 ao aceitar ou rejeitar.
 * Quando o hub avisa, as listas voltam a ser pedidas em fundo e a simulação mantém-se, a não ser
 * que o pedido simulado já não esteja pendente.
 */
@Component({
  selector: 'app-gerir-pedidos',
  imports: [DataPortugalPipe, MapaComponent, NgTemplateOutlet, PontosDaRotaComponent, RouterLink],
  template: `@if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
    <h3>Pedidos pendentes</h3>
    @for (p of pendentes(); track p.id) {
      <article class="card">
        <!-- UC-F004-02 passo 2: o perfil de quem pediu e a data do pedido (RC24-09). -->
        <p>
          <a [routerLink]="['/utilizadores', p.passageiroId]">{{ p.nome }}</a> ·
          {{ p.recolha || viagem().origem }} <span aria-hidden="true">→</span>
          {{ p.destino || viagem().destino }} · pedido em {{ p.criadoEm | dataPortugal }}
        </p>
        <!-- O nome acessível começa pelo texto visível (WCAG 2.5.3, RC24-12). -->
        <button
          type="button"
          (click)="simular(p.id)"
          [disabled]="ocupado()"
          [attr.aria-label]="'Simular rota: pedido de ' + p.nome"
        >
          Simular rota</button
        ><button
          type="button"
          (click)="decidir(p, 'aceitar')"
          [disabled]="ocupado() || pedidoSimulado() !== p.id"
          [attr.aria-label]="'Aceitar após simulação: pedido de ' + p.nome"
        >
          Aceitar após simulação</button
        ><button
          type="button"
          (click)="decidir(p, 'rejeitar')"
          [disabled]="ocupado()"
          [attr.aria-label]="'Rejeitar o pedido de ' + p.nome"
        >
          Rejeitar
        </button>
      </article>
    } @empty {
      <p>Não existem pedidos pendentes.</p>
    }
    @if (simulacao(); as s) {
      <h3>Simulação antes da decisão</h3>
      <p>{{ resumo(s) }}</p>
      <p>
        Ordem atual:
        <ng-container *ngTemplateOutlet="ordem; context: { $implicit: s.ordemOriginal }" />
      </p>
      <p>
        Ordem com o pedido:
        <ng-container *ngTemplateOutlet="ordem; context: { $implicit: s.ordemSimulada }" />
      </p>
      <p class="muted">A simulação não altera a viagem.</p>
      <app-mapa
        [pontos]="s.rotaSimulada.pontosOrdenados"
        [geometria]="s.rotaSimulada.geometria"
        [aproximada]="s.rotaSimulada.geometriaAproximada"
      />
      <app-pontos-rota [pontos]="s.rotaSimulada.pontosOrdenados" />
    }
    <h3>Passageiros aceites</h3>
    @for (p of aceites(); track p.passageiroId) {
      <p>
        <a [routerLink]="['/utilizadores', p.passageiroId]">{{ p.nome }}</a> ·
        {{ p.recolha || viagem().origem }} <span aria-hidden="true">→</span>
        {{ p.destino || viagem().destino }}
      </p>
    } @empty {
      <p>Ainda não há passageiros aceites.</p>
    }
    <!-- Locais por ordem, com as setas escondidas do leitor de ecrã (RC24-13). -->
    <ng-template #ordem let-locais>
      @for (local of locais; track $index) {
        @if (!$first) {
          <span aria-hidden="true"> → </span>
        }
        {{ local }}
      }
    </ng-template>`,
})
export class GerirPedidosComponent extends PedidoEstado implements OnInit {
  private readonly api = inject(ParticipacoesApiService);
  private readonly tempoReal = inject(TempoRealService);
  /** Viagem do condutor. */
  readonly viagem = input.required<DetalhesViagem>();
  /** Avisa a página de que um pedido foi decidido (para voltar a pedir a viagem). */
  readonly alterada = output<void>();
  readonly pendentes = signal<PedidoPendente[]>([]);
  readonly aceites = signal<PassageiroAceite[]>([]);
  readonly simulacao = signal<SimulacaoPedido | null>(null);
  /** Id do pedido cuja simulação já se tentou (com êxito ou não): só esse se pode aceitar. */
  readonly pedidoSimulado = signal<string | null>(null);
  readonly resumo = resumoImpacto;

  /** Pede as listas ao abrir e sempre que o hub avisa de uma alteração. */
  ngOnInit() {
    this.carregar();
    this.tempoReal.alteracoes
      .pipe(takeUntilDestroyed(this.destruir))
      .subscribe(() => this.recarregarEmFundo());
  }

  /** Pedidos pendentes e passageiros aceites (dois pedidos independentes). */
  carregar() {
    const id = this.viagem().id;
    this.executar(this.api.pendentes(id), (lista) => this.mostrarPendentes(lista));
    this.executar(this.api.passageiros(id), (lista) => this.aceites.set(lista));
  }

  /**
   * Simula a aceitação de um pedido pendente; a rota simulada aparece no mapa. Com êxito, ou com
   * uma falha dos mapas, o pedido fica «simulado» e o botão Aceitar desse pedido fica ativo; na
   * falha aparece também o aviso de que se pode decidir na mesma. Se a falha disser que o pedido
   * ou a viagem mudaram (`estadoMudou`), as listas são relidas e não se oferece decidir.
   */
  simular(pedidoId: string) {
    this.simulacao.set(null);
    this.aviso.set('');
    this.executar(
      this.api.simularAceitacao(this.viagem().id, pedidoId),
      (simulacao) => {
        this.simulacao.set(simulacao);
        this.pedidoSimulado.set(pedidoId);
      },
      (erro) => {
        if (estadoMudou(erro)) {
          this.recarregarEmFundo();
          return;
        }
        this.pedidoSimulado.set(pedidoId);
        this.aviso.set(SIMULACAO_FALHOU);
      },
    );
  }

  /** Aceita (só depois de tentar simular esse pedido) ou rejeita, depois de confirmação. */
  decidir(pedido: PedidoPendente, acao: Extract<AcaoParticipacao, 'aceitar' | 'rejeitar'>) {
    if (acao === 'aceitar' && this.pedidoSimulado() !== pedido.id) return;
    if (!confirm(`Confirmas que pretendes ${acao} o pedido de ${pedido.nome}?`)) return;
    this.executarAcao(
      this.api.decidir(pedido.id, acao),
      () => {
        this.simulacao.set(null);
        this.pedidoSimulado.set(null);
        this.aviso.set('');
        this.carregar();
        this.alterada.emit();
      },
      // O pedido já não está como se via (por exemplo, o passageiro cancelou): relê as listas,
      // sem apagar o erro, para o cartão sair (RC24-14).
      (erro) => {
        if (estadoMudou(erro)) this.recarregarEmFundo();
      },
    );
  }

  /** Aviso do hub: volta a pedir as listas sem apagar o erro nem a simulação. */
  private recarregarEmFundo() {
    const id = this.viagem().id;
    this.consultarEmFundo(this.api.pendentes(id), (lista) => this.mostrarPendentes(lista));
    this.consultarEmFundo(this.api.passageiros(id), (lista) => this.aceites.set(lista));
  }

  /** Mostra os pendentes; se o pedido simulado já não estiver pendente, a simulação sai. */
  private mostrarPendentes(lista: PedidoPendente[]) {
    this.pendentes.set(lista);
    const simulado = this.pedidoSimulado();
    if (simulado && !lista.some((p) => p.id === simulado)) {
      this.simulacao.set(null);
      this.pedidoSimulado.set(null);
      this.aviso.set('');
    }
  }
}

/**
 * Indica se uma falha diz que o pedido ou a viagem já não estão como se viam: 409 (pedido já
 * decidido ou cancelado, sem lugares, viagem não ativa) ou 404 (pedido que já não existe). As
 * falhas dos mapas (502, 503, 504) e da rede não contam: nessas pode-se decidir na mesma.
 */
function estadoMudou(erro: ErroApi): boolean {
  return erro.status === 409 || erro.status === 404;
}
