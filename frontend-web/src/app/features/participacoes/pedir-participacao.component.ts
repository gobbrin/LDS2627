import { Component, computed, inject, Injector, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ErroApi } from '../../core/erro-api';
import { ImpactoSimulado, PontosDoPedido } from '../../shared/models/participacao';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { PedidoEstado } from '../../shared/pedido-estado';
import { MapaComponent } from '../../shared/mapa.component';
import { PontosDaRotaComponent } from '../../shared/pontos-da-rota.component';
import { DetalhesViagem } from '../../shared/models/viagem';
import { ParticipacoesApiService } from './participacoes-api.service';
import { motivoSemPedidos, podeCancelar } from './pode-cancelar';
import { resumoImpacto } from './resumo-impacto';

/** Erro de um pedido sem pontos (P-20): o mesmo texto do mobile. */
export const SEM_PONTOS = 'Indica pelo menos um ponto (recolha ou destino).';

/**
 * Pedido de participação do passageiro (F004, RF-F004-01, RF-F004-22, P-20).
 * Recebe: a viagem aberta. Emite `enviado` depois de enviar ou cancelar o pedido.
 * O passageiro indica a recolha, o destino ou os dois; pode simular o impacto antes de enviar
 * (`simular-pedido`, não grava nada). Mudar um ponto apaga a simulação, que deixaria de servir.
 * Quem já tem um pedido pendente ou aceite nesta viagem não vê o formulário (a API responderia
 * 409): vê o estado e o botão «Cancelar pedido» (com confirmação, como no mobile e no ecrã
 * «Detalhes» do protótipo), mais a ligação para «Os meus pedidos». Esse pedido vem
 * no detalhe da viagem (`minhaParticipacao`), que a página volta a pedir a cada aviso do hub:
 * rejeitado ou cancelado, o formulário reaparece.
 * Numa viagem que não aceita pedidos (não ativa, já partida ou cheia) o formulário não aparece e
 * diz-se porquê (RC24-11). Os botões ficam ativos: sem nenhum ponto, ou com um erro da API sobre
 * os pontos (400 ou 422), o erro aparece junto dos campos e o foco vai para o campo a corrigir
 * (RC24-18). Nos outros erros (409, 503…) aparece o alerta e o foco não muda.
 */
@Component({
  selector: 'app-pedir-participacao',
  imports: [FormsModule, MapaComponent, PontosDaRotaComponent, RouterLink],
  template: `@if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
    @if (pedidoAtivo(); as p) {
      @if (erro()) {
        <p role="alert">{{ erro() }}</p>
      }
      <p>
        Já tens um pedido {{ p.estado === 'Aceite' ? 'aceite' : 'pendente' }} nesta viagem. Vê todos
        os teus pedidos em <a routerLink="/participacoes">Os meus pedidos</a>.
      </p>
      @if (cancelavel()) {
        <button type="button" (click)="cancelar(p.id)" [disabled]="ocupado()">
          Cancelar pedido
        </button>
      } @else if (cancelado() !== p.id) {
        <p class="muted">Este pedido aceite já não se pode cancelar: a viagem já partiu.</p>
      }
    } @else if (motivo()) {
      <!-- RC24-11: a viagem não aceita pedidos; diz-se porquê em vez de mostrar o formulário. -->
      <p>{{ motivo() }}</p>
    } @else {
      <form (ngSubmit)="pedir()">
        <label
          >Recolha<input
            id="recolha"
            name="recolha"
            [(ngModel)]="recolha"
            (ngModelChange)="mudarPonto()"
            maxlength="200"
            autocomplete="off"
            aria-describedby="ajuda-pontos erro-pontos" /></label
        ><label
          >Destino do passageiro<input
            id="destino-pedido"
            name="destino"
            [(ngModel)]="destino"
            (ngModelChange)="mudarPonto()"
            maxlength="200"
            autocomplete="off"
            aria-describedby="ajuda-pontos erro-pontos"
        /></label>
        <p class="muted" id="ajuda-pontos">
          Indica a recolha, o destino ou os dois; o ponto em branco segue a origem ou o destino da
          viagem. O pedido não reserva lugar: aguarda a decisão do condutor.
        </p>
        <!-- Erro dos pontos (falta de pontos ou resposta da API), junto dos campos (RC24-18). -->
        @if (erroPontos()) {
          <p class="field-error" id="erro-pontos">{{ erroPontos() }}</p>
        }
        @if (erro()) {
          <!-- Só um erro sobre os pontos é descrição dos campos (aria-describedby). -->
          <p role="alert" [attr.id]="erroDosPontos() ? 'erro-pontos' : null">{{ erro() }}</p>
        }
        <button type="button" (click)="simular()" [disabled]="ocupado()">Simular impacto</button
        ><button type="submit" [disabled]="ocupado()">Enviar pedido</button>
      </form>
    }
    @if (simulacao(); as s) {
      <h3>Impacto do teu pedido</h3>
      <p>{{ resumo(s) }}</p>
      <p class="muted">A simulação não envia o pedido nem altera a viagem.</p>
      <app-mapa
        [pontos]="s.rotaSimulada.pontosOrdenados"
        [geometria]="s.rotaSimulada.geometria"
        [aproximada]="s.rotaSimulada.geometriaAproximada"
      />
      <app-pontos-rota [pontos]="s.rotaSimulada.pontosOrdenados" />
    }`,
})
export class PedirParticipacaoComponent extends PedidoEstado {
  private readonly api = inject(ParticipacoesApiService);
  private readonly injector = inject(Injector);
  /** Viagem onde se pede lugar. */
  readonly viagem = input.required<DetalhesViagem>();
  /** Avisa a página de que o pedido foi enviado ou cancelado (para voltar a pedir a viagem). */
  readonly enviado = output<void>();
  readonly simulacao = signal<ImpactoSimulado | null>(null);
  readonly resumo = resumoImpacto;
  /**
   * Pedido pendente ou aceite do próprio nesta viagem (RF-F004-06), lido do detalhe
   * (`minhaParticipacao`); `null` se não houver, e então aparece o formulário.
   */
  readonly pedidoAtivo = computed(() => this.viagem().minhaParticipacao);
  /** Id do pedido que acabou de ser cancelado, até a página reler a viagem (evita um segundo cancelamento). */
  readonly cancelado = signal<string | null>(null);
  /**
   * Verdadeiro se o pedido ativo ainda se pode cancelar (RF-F004-16: o aceite, só antes da
   * partida) e não acabou de ser cancelado.
   */
  readonly cancelavel = computed(() => {
    const pedido = this.pedidoAtivo();
    if (!pedido) return false;
    return podeCancelar(pedido.estado, this.viagem().partidaEm) && this.cancelado() !== pedido.id;
  });
  /** Motivo por que a viagem não aceita pedidos; vazio se aceita (RC24-11). */
  readonly motivo = computed(() => motivoSemPedidos(this.viagem()));
  /** Erro do formulário antes de pedir à API (sem pontos); vazio se não houver. */
  readonly erroPontos = signal('');
  /** Verdadeiro se o último erro da API foi sobre os pontos (400 ou 422). */
  readonly erroDosPontos = signal(false);
  recolha = '';
  destino = '';

  /** Mudar um ponto apaga a simulação (deixava de servir) e o erro dos pontos. */
  mudarPonto() {
    this.simulacao.set(null);
    this.erroPontos.set('');
  }

  /** Simula o pedido antes de o enviar (RF-F004-22). Não grava nada. */
  simular() {
    if (!this.temPontos()) return;
    this.simulacao.set(null);
    this.executar(
      this.api.simularPedido(this.viagem().id, this.pontos()),
      (simulacao) => this.simulacao.set(simulacao),
      (erro) => this.tratarErroDosPontos(erro),
    );
  }

  /** Envia o pedido de participação; fica pendente até o condutor decidir (RF-F004-01). */
  pedir() {
    if (!this.temPontos()) return;
    this.aviso.set('');
    this.executarAcao(
      this.api.pedir(this.viagem().id, this.pontos()),
      () => this.pedidoEnviado(),
      (erro) => this.tratarErroDosPontos(erro),
    );
  }

  /**
   * Confirma que há pelo menos um ponto (P-20). Sem nenhum, mostra o erro junto dos campos e
   * leva o foco à recolha. Devolve verdadeiro se se pode pedir à API.
   */
  private temPontos() {
    this.erroPontos.set('');
    this.erroDosPontos.set(false);
    if (this.recolha.trim() || this.destino.trim()) return true;
    this.erro.set('');
    this.erroPontos.set(SEM_PONTOS);
    focarDepoisDeDesenhar(this.injector, 'recolha');
    return false;
  }

  /**
   * Depois de um erro da API sobre os pontos (400 ou 422: local não encontrado ou igual ao da
   * viagem), leva o foco ao campo preenchido, que o erro descreve: a recolha, se tiver texto;
   * senão, o destino. Nos outros erros os campos estão certos e o foco fica onde está.
   */
  private tratarErroDosPontos(erro: ErroApi) {
    if (erro.status !== 400 && erro.status !== 422) return;
    this.erroDosPontos.set(true);
    focarDepoisDeDesenhar(this.injector, this.recolha.trim() ? 'recolha' : 'destino-pedido');
  }

  /** O pedido foi criado: avisa, limpa o formulário e pede à página que releia a viagem. */
  private pedidoEnviado() {
    // A página volta a pedir a viagem (`enviado`), que já traz o pedido em `minhaParticipacao`.
    this.aviso.set('Pedido enviado. Aguarda a decisão do condutor.');
    this.simulacao.set(null);
    this.recolha = '';
    this.destino = '';
    this.enviado.emit();
  }

  /**
   * Cancela o pedido pendente (RF-F004-15) ou aceite (RF-F004-16) do próprio, depois de
   * confirmação. Recebe o id do pedido (`minhaParticipacao.id`). Se correr bem, avisa a página,
   * que relê a viagem: o formulário volta e os lugares disponíveis mudam.
   */
  cancelar(pedidoId: string) {
    if (!confirm('Confirmas que pretendes cancelar o teu pedido nesta viagem?')) return;
    this.aviso.set('');
    this.executarAcao(this.api.decidir(pedidoId, 'cancelar'), () => {
      this.aviso.set('Pedido cancelado.');
      this.cancelado.set(pedidoId);
      this.enviado.emit();
    });
  }

  /** Pontos do pedido: um ponto em branco vai como `null` e segue a viagem (P-20). */
  private pontos(): PontosDoPedido {
    return { recolha: this.recolha.trim() || null, destino: this.destino.trim() || null };
  }
}
