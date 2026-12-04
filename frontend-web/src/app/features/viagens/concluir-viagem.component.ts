import { Component, DestroyRef, inject, Injector, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { ViagemApiService } from './viagem-api.service';

/**
 * Conclusão manual de uma viagem ativa que já partiu (UC-F002-05, fluxo alternativo A1, decisão
 * de 26/11): o mesmo efeito da conclusão automática (RF-F002-12) sem esperar pela chegada. Ao
 * concluir, o backend cancela os pedidos pendentes (RF-F004-19). Só depois de concluída os
 * participantes se podem avaliar (F007). Recebe: o id da viagem. Pede confirmação na própria
 * página, com o foco no «Não» (a opção segura), e devolve o foco ao botão se o condutor desistir.
 * Emite `concluida` (204) ou `conflito` com a mensagem da API (409, por exemplo «ainda por
 * partir»); nos dois casos a página volta a ler a viagem.
 */
@Component({
  selector: 'app-concluir-viagem',
  template: `<section aria-labelledby="titulo-concluir">
    <h2 id="titulo-concluir">Concluir viagem</h2>
    @if (aConfirmar()) {
      <p>
        A viagem passa a concluída, os pedidos pendentes são cancelados e os participantes podem
        avaliar-se. Confirmas?
      </p>
      <div class="acoes">
        <button class="primary" type="button" [disabled]="aEnviar()" (click)="concluir()">
          {{ aEnviar() ? 'A concluir…' : 'Sim, concluir' }}
        </button>
        <button id="manter-por-concluir" type="button" [disabled]="aEnviar()" (click)="desistir()">
          Não
        </button>
      </div>
    } @else {
      <button id="concluir-viagem" type="button" (click)="pedirConfirmacao()">
        Concluir viagem
      </button>
    }
    @if (erro()) {
      <p class="field-error" role="alert">{{ erro() }}</p>
    }
  </section>`,
})
export class ConcluirViagemComponent {
  private readonly api = inject(ViagemApiService);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  readonly viagemId = input.required<string>();
  readonly concluida = output<void>();
  readonly conflito = output<string>();
  readonly aConfirmar = signal(false);
  readonly aEnviar = signal(false);
  readonly erro = signal('');

  /** Mostra a pergunta de confirmação e põe o foco no «Não» (RC22-07). */
  pedirConfirmacao() {
    this.erro.set('');
    this.aConfirmar.set(true);
    focarDepoisDeDesenhar(this.injector, 'manter-por-concluir');
  }

  /** Esconde a pergunta e devolve o foco ao botão «Concluir viagem» (RC22-07). */
  desistir() {
    this.erro.set('');
    this.aConfirmar.set(false);
    focarDepoisDeDesenhar(this.injector, 'concluir-viagem');
  }

  /** `POST /viagens/{id}/concluir` (sem corpo). */
  concluir() {
    if (this.aEnviar()) return;
    this.erro.set('');
    this.aEnviar.set(true);
    this.api
      .concluir(this.viagemId())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aEnviar.set(false)),
      )
      .subscribe({
        next: () => this.concluida.emit(),
        error: (erro: ErroApi) => {
          if (erro.status === 409) this.conflito.emit(erro.message);
          else this.erro.set(erro.message);
        },
      });
  }
}
