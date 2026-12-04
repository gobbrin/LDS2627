import { Component, inject, Injector, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { SessaoService } from '../../core/sessao.service';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { AvisoDaViagem } from '../../shared/models/comunicacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { GUID } from '../../shared/validadores';
import { ViagemApiService } from '../viagens/viagem-api.service';
import { ComunicacaoApiService } from './comunicacao-api.service';

/** Tamanho máximo de um aviso (P-28). */
export const MAX_AVISO = 100;

/**
 * Avisos de uma viagem (F005, RF-F005-05 a RF-F005-07, RF-F005-10).
 * O condutor publica avisos para os passageiros aceites, só com a viagem Ativa (fora disso o
 * formulário não aparece); condutor e aceites leem a lista, mais recentes primeiro. Quem não
 * participa recebe 403 da API, mostrado tal como vem.
 */
@Component({
  selector: 'app-avisos-page',
  imports: [DataPortugalPipe, FormsModule, RouterLink],
  template: `<section class="panel">
    <a [routerLink]="['/pesquisa', id]">Voltar à viagem</a>
    <h1>Avisos da viagem</h1>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    <!-- Região sempre presente: a confirmação da publicação é anunciada (RC25-08). -->
    <p role="status">{{ aviso() }}</p>
    <button type="button" (click)="carregar()" [disabled]="ocupado()">Atualizar avisos</button>
    <!-- Só se publicam avisos em viagens ativas (UC-F005-04 E3): fora delas não há formulário. -->
    @if (condutor() && !ativa()) {
      <p class="muted">Só se publicam avisos em viagens ativas.</p>
    }
    @if (condutor() && ativa()) {
      <form (ngSubmit)="enviar()">
        <!-- O id do campo não pode ser «conteudo»: é o do <main> da moldura (app.ts) e o foco
             iria para lá em vez de vir para o campo (V6-02, V6-04). -->
        <label
          >Aviso aos passageiros aceites<textarea
            id="texto-aviso"
            name="conteudo"
            [(ngModel)]="conteudo"
            (ngModelChange)="erroCampo.set('')"
            [attr.maxlength]="maximo"
            aria-describedby="ajuda-aviso erro-aviso"
          ></textarea></label
        ><small id="ajuda-aviso" class="muted"
          >Até {{ maximo }} caracteres ({{ conteudo.length }}/{{ maximo }}).</small
        >
        <!-- O botão fica ativo: vazio, diz o que falta junto do campo (RC28-10). -->
        @if (erroCampo()) {
          <p class="field-error" id="erro-aviso">{{ erroCampo() }}</p>
        }
        <button type="submit" [disabled]="ocupado()">Publicar aviso</button>
      </form>
    }
    @for (a of avisos(); track a.id) {
      <article class="card">
        <p class="texto-livre">{{ a.conteudo }}</p>
        <small>{{ a.criadoEm | dataPortugal }}</small>
      </article>
    } @empty {
      <!-- O estado vazio só depois de a lista chegar: não durante o pedido nem com erro (RC25-15). -->
      @if (carregados()) {
        <p>Sem avisos disponíveis.</p>
      } @else if (!erro()) {
        <p role="status">A carregar os avisos…</p>
      }
    }
  </section>`,
})
export class AvisosPage extends PedidoEstado {
  private readonly api = inject(ComunicacaoApiService);
  private readonly viagens = inject(ViagemApiService);
  private readonly sessao = inject(SessaoService);
  private readonly injector = inject(Injector);
  readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  readonly maximo = MAX_AVISO;
  readonly condutor = signal(false);
  /** Verdadeiro se a viagem está Ativa: só aí o condutor pode publicar (RC25-D2). */
  readonly ativa = signal(false);
  readonly avisos = signal<AvisoDaViagem[]>([]);
  /** Verdadeiro depois de a lista de avisos chegar pelo menos uma vez. */
  readonly carregados = signal(false);
  /** Erro do campo antes de pedir à API (aviso vazio); vazio se não houver. */
  readonly erroCampo = signal('');
  conteudo = '';

  constructor() {
    super();
    // Um identificador mal formado nunca existe; o ApiClient recusaria o caminho.
    if (!GUID.test(this.id)) {
      this.erro.set('Viagem não encontrada.');
      return;
    }
    // O detalhe da viagem diz se quem vê é o condutor (só ele publica) e se a viagem está ativa.
    this.executar(this.viagens.consultar(this.id), (viagem) => {
      this.condutor.set(this.sessao.eUtilizadorAtual(viagem.condutorId));
      this.ativa.set(viagem.estado === 'Ativa');
    });
    this.carregar();
  }

  /** Pede os avisos da viagem (`GET /viagens/{id}/avisos`, RF-F005-06). */
  carregar() {
    if (!GUID.test(this.id)) return;
    this.executar(this.api.avisos(this.id), (avisos) => {
      this.avisos.set(avisos);
      this.carregados.set(true);
    });
  }

  /**
   * Publica um aviso (1 a 100 caracteres; só o condutor, em viagem ativa), confirma o envio
   * (UC-F005-04 passo 7, RC25-08) e relê a lista. Vazio, mostra o erro junto do campo e leva o
   * foco para ele (RC28-10).
   */
  enviar() {
    const conteudo = this.conteudo.trim();
    this.aviso.set('');
    if (!conteudo) {
      this.erroCampo.set('Escreve o aviso.');
      focarDepoisDeDesenhar(this.injector, 'texto-aviso');
      return;
    }
    if (conteudo.length > MAX_AVISO || !this.condutor() || !this.ativa()) return;
    this.executarAcao(this.api.publicarAviso(this.id, conteudo), () => {
      this.conteudo = '';
      this.aviso.set('Aviso enviado aos passageiros aceites.');
      this.carregar();
    });
  }
}
