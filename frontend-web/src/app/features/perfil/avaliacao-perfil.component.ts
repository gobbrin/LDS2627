import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { AvaliacaoRegistada, ResumoAvaliacoes } from '../../shared/models/historico';
import { PedidoEstado } from '../../shared/pedido-estado';
import { HistoricoApiService } from '../historico/historico-api.service';

/**
 * Estado do bloco «A tua avaliação»:
 * - `a-carregar`: à espera de `/minha` (e, se preciso, de `/viagem-comum`);
 * - `erro`: uma leitura falhou sem ser 404; mostra o erro e «Tentar novamente»;
 * - `avaliada`: já há avaliação própria, que se altera com PUT;
 * - `por-avaliar`: ainda não há, mas viajaram juntos; cria-se com POST;
 * - `sem-viagem`: não viajaram juntos numa viagem concluída; não há controlo.
 */
type EstadoAvaliacao = 'a-carregar' | 'erro' | 'avaliada' | 'por-avaliar' | 'sem-viagem';

/**
 * Avaliação dada a outra pessoa, no perfil público dela (UC-F007-01 a 03, RC27-D1).
 * Recebe: o id da pessoa avaliada. Lê `/minha`: com 200 mostra o valor e altera-o com PUT; com
 * 404 lê `/viagem-comum`: com 200 permite criar com POST, com 404 explica que só se avalia depois
 * de viajarem juntos. Depois de guardar, emite a nova média e o novo número (`resumoAtualizado`),
 * para a página os mostrar sem recarregar. A página só o usa no perfil de outra pessoa.
 */
@Component({
  selector: 'app-avaliacao-perfil',
  imports: [DataPortugalPipe, FormsModule],
  template: `<section aria-labelledby="titulo-avaliacao-perfil">
    <h3 id="titulo-avaliacao-perfil">A tua avaliação</h3>
    @switch (estado()) {
      @case ('a-carregar') {
        <p role="status">A carregar a tua avaliação…</p>
      }
      @case ('erro') {
        <p role="alert">{{ erro() }}</p>
        <button type="button" (click)="carregar()">Tentar novamente</button>
      }
      @case ('sem-viagem') {
        <p class="muted">Só podes avaliar esta pessoa depois de viajarem juntos.</p>
      }
      @default {
        @if (minha(); as m) {
          <p>A tua avaliação: {{ m.classificacao }} de 5 (dada em {{ m.data | dataPortugal }}).</p>
        } @else {
          <p>Ainda não avaliaste esta pessoa.</p>
        }
        @if (erro()) {
          <p role="alert">{{ erro() }}</p>
        }
        @if (aviso()) {
          <p role="status">{{ aviso() }}</p>
        }
        <form (ngSubmit)="guardar()">
          <label
            >Classificação<select name="classificacao" [(ngModel)]="classificacao">
              @for (valor of valores; track valor) {
                <option [ngValue]="valor">{{ valor }} de 5</option>
              }
            </select></label
          >
          <p class="muted">A avaliação é anónima: o perfil mostra só a média e o número.</p>
          <button type="submit" [disabled]="ocupado()">
            {{ minha() ? 'Alterar avaliação' : 'Publicar avaliação' }}
          </button>
        </form>
      }
    }
  </section>`,
})
export class AvaliacaoPerfilComponent extends PedidoEstado implements OnInit {
  private readonly api = inject(HistoricoApiService);
  /** Id da pessoa cujo perfil está aberto (a avaliada). */
  readonly avaliadoId = input.required<string>();
  /** Nova média e novo número, depois de criar ou alterar a avaliação. */
  readonly resumoAtualizado = output<ResumoAvaliacoes>();
  /** Valores possíveis (RF-F007-02): uma lista fechada, sem valores inválidos. */
  readonly valores = [1, 2, 3, 4, 5];
  readonly estado = signal<EstadoAvaliacao>('a-carregar');
  /** Avaliação que o próprio já deu; `null` enquanto não houver. */
  readonly minha = signal<AvaliacaoRegistada | null>(null);
  /** Viagem concluída em comum, necessária ao POST; `null` se ainda não se sabe ou não há. */
  private viagemId: string | null = null;
  classificacao = 5;

  ngOnInit() {
    this.carregar();
  }

  /** Lê a avaliação própria; se não houver (404), procura a viagem em comum. */
  carregar() {
    this.estado.set('a-carregar');
    this.aviso.set('');
    this.executar(
      this.api.minhaAvaliacao(this.avaliadoId()),
      (avaliacao) => {
        if (avaliacao) {
          this.mostrarAvaliacao(avaliacao);
          return;
        }
        this.procurarViagemEmComum();
      },
      () => this.estado.set('erro'),
    );
  }

  /** Sem avaliação própria: só se pode criar se houver uma viagem concluída em comum. */
  private procurarViagemEmComum() {
    this.executar(
      this.api.viagemEmComum(this.avaliadoId()),
      (comum) => {
        this.viagemId = comum?.viagemId ?? null;
        this.estado.set(comum ? 'por-avaliar' : 'sem-viagem');
      },
      () => this.estado.set('erro'),
    );
  }

  /** Mostra a avaliação própria e põe o seu valor no seletor, pronto a alterar. */
  private mostrarAvaliacao(avaliacao: AvaliacaoRegistada) {
    this.minha.set(avaliacao);
    this.classificacao = avaliacao.classificacao;
    this.estado.set('avaliada');
  }

  /** Altera (PUT) a avaliação que já existe, ou cria-a (POST) com a viagem em comum. */
  guardar() {
    const viagemId = this.viagemId;
    const pedido =
      this.estado() === 'por-avaliar' && viagemId
        ? this.api.avaliar(viagemId, this.avaliadoId(), this.classificacao)
        : this.api.alterarAvaliacao(this.avaliadoId(), this.classificacao);
    this.executarAcao(pedido, (avaliacao) => {
      this.mostrarAvaliacao(avaliacao);
      this.aviso.set('Avaliação guardada.');
      this.atualizarResumo();
    });
  }

  /** Lê a média e o número de novo (RF-F007-09) e entrega-os à página. */
  private atualizarResumo() {
    this.executar(this.api.resumoAvaliacoes(this.avaliadoId()), (resumo) =>
      this.resumoAtualizado.emit(resumo),
    );
  }
}
