import { Component, Injector, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { SessaoService } from '../../core/sessao.service';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { AvaliacaoRegistada } from '../../shared/models/historico';
import { PassageiroAceite } from '../../shared/models/participacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { ParticipacoesApiService } from '../participacoes/participacoes-api.service';
import { ViagemApiService } from '../viagens/viagem-api.service';
import { HistoricoApiService } from './historico-api.service';

/** Texto do erro de uma classificação inválida (o da ST-WEB-F007-02 e da API). */
export const CLASSIFICACAO_INVALIDA = 'A classificação deve ser um número inteiro entre 1 e 5.';

/** Dados da viagem que o formulário usa; servem o histórico e o detalhe da viagem. */
export interface ViagemParaAvaliar {
  id: string;
  origem: string;
  destino: string;
}

/** Pessoa que se pode avaliar numa viagem concluída. */
interface Pessoa {
  id: string;
  nome: string;
}

/**
 * Avaliação dos participantes de uma viagem concluída (F007, RF-F007-01 a RF-F007-10).
 * Recebe: a viagem e se o próprio foi o condutor. O condutor avalia os passageiros aceites; o
 * passageiro avalia o condutor e os outros passageiros aceites. Se já houver avaliação própria
 * (`/minha`), mostra-se e altera-se com PUT; senão, cria-se com POST. O perfil público mostra
 * só a média e o número de avaliações.
 * Ao abrir, o foco vai para o título do formulário; «Fechar» emite `fechar` (RC27-06). O botão de
 * submeter fica ativo: sem pessoa ou com uma classificação inválida, o erro aparece junto do campo
 * e o foco vai para ele (RC27-07). Se a criação der 409 (já avaliou noutro dispositivo), relê a
 * avaliação própria e o botão passa a «Alterar avaliação» (UC-F007-01 E4, RC27-03).
 */
@Component({
  selector: 'app-avaliar-participante',
  imports: [DataPortugalPipe, FormsModule],
  template: `<h2 id="titulo-avaliar" tabindex="-1">Avaliar participante</h2>
    <p>{{ viagem().origem }} <span aria-hidden="true">→</span> {{ viagem().destino }}</p>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    @if (aviso()) {
      <p role="status">{{ aviso() }}</p>
    }
    <form (ngSubmit)="avaliar()">
      <label
        >Participante<select
          id="pessoa"
          name="pessoa"
          [(ngModel)]="avaliadoId"
          (ngModelChange)="escolherPessoa($event)"
          aria-describedby="erro-pessoa"
        >
          <option value="">Selecionar</option>
          @for (p of pessoas(); track p.id) {
            <option [value]="p.id">{{ p.nome }}</option>
          }
        </select></label
      >
      @if (erroPessoa()) {
        <p class="field-error" id="erro-pessoa">{{ erroPessoa() }}</p>
      }
      @if (avaliacaoAtual(); as atual) {
        <p>
          A tua avaliação atual: {{ atual.classificacao }} em 5 (avaliado em
          {{ atual.data | dataPortugal }}). Podes alterá-la.
        </p>
      }
      <label
        >Classificação (1 a 5)<input
          id="classificacao"
          name="classificacao"
          type="number"
          min="1"
          max="5"
          step="1"
          [(ngModel)]="classificacao"
          (ngModelChange)="erroClassificacao.set('')"
          aria-describedby="erro-classificacao"
      /></label>
      @if (erroClassificacao()) {
        <p class="field-error" id="erro-classificacao">{{ erroClassificacao() }}</p>
      }
      <p class="muted">O perfil público mostra só a média e o número de avaliações.</p>
      <!-- Botão sempre ativo: um valor inválido diz o que falta junto do campo (RC27-07). -->
      <button type="submit" [disabled]="ocupado()">
        {{ avaliacaoAtual() ? 'Alterar avaliação' : 'Publicar avaliação' }}</button
      ><button type="button" (click)="fechar.emit()">Fechar</button>
    </form>`,
})
export class AvaliarParticipanteComponent extends PedidoEstado implements OnInit {
  private readonly api = inject(HistoricoApiService);
  private readonly participacoes = inject(ParticipacoesApiService);
  private readonly viagens = inject(ViagemApiService);
  private readonly sessao = inject(SessaoService);
  private readonly injector = inject(Injector);
  /** Viagem concluída a avaliar. */
  readonly viagem = input.required<ViagemParaAvaliar>();
  /** Verdadeiro quando o próprio foi o condutor desta viagem. */
  readonly comoCondutor = input(false);
  /** Pedido para fechar o formulário (a página esconde-o). */
  readonly fechar = output<void>();
  /** Erros dos campos antes de pedir à API; vazios se não houver. */
  readonly erroPessoa = signal('');
  readonly erroClassificacao = signal('');
  readonly pessoas = signal<Pessoa[]>([]);
  /** Avaliação que o próprio já deu à pessoa escolhida; `null` se ainda não avaliou. */
  readonly avaliacaoAtual = signal<AvaliacaoRegistada | null>(null);
  avaliadoId = '';
  classificacao = 5;

  /** Pede as pessoas que se podem avaliar nesta viagem. */
  ngOnInit() {
    focarDepoisDeDesenhar(this.injector, 'titulo-avaliar');
    const viagemId = this.viagem().id;
    const passageiros = this.participacoes.passageiros(viagemId);
    if (this.comoCondutor()) {
      this.executar(passageiros, (lista) => this.pessoas.set(lista.map(paraPessoa)));
      return;
    }
    // O passageiro avalia o condutor (do detalhe da viagem) e os outros passageiros aceites.
    this.executar(forkJoin({ detalhe: this.viagens.consultar(viagemId), passageiros }), (r) => {
      const condutor = { id: r.detalhe.condutorId, nome: r.detalhe.condutor?.nome ?? 'Condutor' };
      const outros = r.passageiros
        .map(paraPessoa)
        .filter((p) => !this.sessao.eUtilizadorAtual(p.id));
      this.pessoas.set([condutor, ...outros]);
    });
  }

  /**
   * Ao escolher alguém, vai buscar a avaliação própria já dada (404 = ainda não avaliou).
   * Se, entretanto, foi escolhida outra pessoa, a resposta já não interessa e é ignorada: senão
   * a avaliação de A ficaria mostrada com B escolhido e o PUT de B daria 404.
   */
  escolherPessoa(id: string) {
    this.avaliacaoAtual.set(null);
    this.aviso.set('');
    this.erroPessoa.set('');
    if (!id) return;
    this.executar(this.api.minhaAvaliacao(id), (avaliacao) => {
      if (this.avaliadoId !== id) return;
      this.avaliacaoAtual.set(avaliacao);
      if (avaliacao) this.classificacao = avaliacao.classificacao;
    });
  }

  /**
   * Só se avalia uma pessoa da lista, com um número inteiro de 1 a 5 (RF-F007-02). Se faltar
   * alguma coisa, mostra o erro junto do campo e leva-lhe o foco. Devolve verdadeiro se é válido.
   */
  private validar() {
    if (!this.pessoas().some((p) => p.id === this.avaliadoId)) {
      this.erroPessoa.set('Escolhe o participante a avaliar.');
      focarDepoisDeDesenhar(this.injector, 'pessoa');
      return false;
    }
    const valor = this.classificacao;
    if (!Number.isInteger(valor) || valor < 1 || valor > 5) {
      this.erroClassificacao.set(CLASSIFICACAO_INVALIDA);
      focarDepoisDeDesenhar(this.injector, 'classificacao');
      return false;
    }
    return true;
  }

  /** Cria (POST) ou altera (PUT) a avaliação, conforme já exista uma avaliação própria. */
  avaliar() {
    if (this.ocupado() || !this.validar()) return;
    const id = this.avaliadoId;
    const pedido = this.avaliacaoAtual()
      ? this.api.alterarAvaliacao(id, this.classificacao)
      : this.api.avaliar(this.viagem().id, id, this.classificacao);
    this.executarAcao(
      pedido,
      (avaliacao) => {
        this.avaliacaoAtual.set(avaliacao);
        this.aviso.set('Avaliação guardada.');
      },
      (erro) => {
        if (erro.status === 409) this.relerAvaliacaoAtual(id);
      },
    );
  }

  /**
   * Depois do 409 «Já existe uma avaliação…» (UC-F007-01 E4, RC27-03), vai buscar a avaliação
   * própria sem apagar o erro: aparece «A tua avaliação atual» e o botão passa a «Alterar».
   */
  private relerAvaliacaoAtual(id: string) {
    this.consultarEmFundo(this.api.minhaAvaliacao(id), (avaliacao) => {
      if (this.avaliadoId === id) this.avaliacaoAtual.set(avaliacao);
    });
  }
}

/** Converte um passageiro aceite numa pessoa a avaliar (id do utilizador e nome). */
function paraPessoa(passageiro: PassageiroAceite): Pessoa {
  return { id: passageiro.passageiroId, nome: passageiro.nome };
}
