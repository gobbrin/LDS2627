import { Component, DestroyRef, inject, Injector, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { ViagemApiService } from './viagem-api.service';

/**
 * Indisponibilização de uma viagem ativa, com confirmação na própria página (RF-F002-09,
 * RF-F002-10, P-25). Recebe: o id da viagem. Emite `indisponibilizada` quando a API responde
 * 204 e `conflito` (com a mensagem da API) quando a viagem já não está ativa (409); nos dois
 * casos a página volta a ler a viagem. Os outros erros ficam junto do botão.
 */
@Component({
  selector: 'app-indisponibilizar-viagem',
  template: `<section class="zona-indisponibilizar" aria-labelledby="titulo-indisponibilizar">
    <h2 id="titulo-indisponibilizar">Indisponibilizar viagem</h2>
    @if (aConfirmar()) {
      <p>
        Os pedidos pendentes e as participações aceites serão cancelados. A viagem não é eliminada,
        mas deixa de poder ser alterada. Queres continuar?
      </p>
      <div class="acoes">
        <button class="perigo" type="button" [disabled]="aEnviar()" (click)="indisponibilizar()">
          {{ aEnviar() ? 'A indisponibilizar…' : 'Sim, indisponibilizar' }}
        </button>
        <button id="manter-viagem" type="button" [disabled]="aEnviar()" (click)="desistir()">
          Não
        </button>
      </div>
    } @else {
      <p class="muted">A viagem deixa de estar disponível, mas o registo é preservado.</p>
      <button
        id="indisponibilizar-viagem"
        class="perigo"
        type="button"
        (click)="pedirConfirmacao()"
      >
        Indisponibilizar
      </button>
    }
    @if (erro()) {
      <p class="field-error" role="alert">{{ erro() }}</p>
    }
  </section>`,
})
export class IndisponibilizarViagemComponent {
  private readonly api = inject(ViagemApiService);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  readonly viagemId = input.required<string>();
  readonly indisponibilizada = output<void>();
  readonly conflito = output<string>();
  readonly aConfirmar = signal(false);
  readonly aEnviar = signal(false);
  readonly erro = signal('');

  /** Mostra o aviso das consequências e põe o foco no «Não» (a opção segura). */
  pedirConfirmacao() {
    this.erro.set('');
    this.aConfirmar.set(true);
    focarDepoisDeDesenhar(this.injector, 'manter-viagem');
  }

  /** Esconde o aviso e devolve o foco ao botão «Indisponibilizar». */
  desistir() {
    this.erro.set('');
    this.aConfirmar.set(false);
    focarDepoisDeDesenhar(this.injector, 'indisponibilizar-viagem');
  }

  /** `POST /viagens/{id}/indisponibilizar` (sem corpo). */
  indisponibilizar() {
    if (this.aEnviar()) return;
    this.erro.set('');
    this.aEnviar.set(true);
    this.api
      .indisponibilizar(this.viagemId())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aEnviar.set(false)),
      )
      .subscribe({
        next: () => this.indisponibilizada.emit(),
        error: (erro: ErroApi) => {
          // A viagem já não está ativa: a página mostra a mensagem junto do estado atualizado.
          if (erro.status === 409) this.conflito.emit(erro.message);
          else this.erro.set(erro.message);
        },
      });
  }
}
