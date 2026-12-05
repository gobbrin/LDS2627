import {
  afterNextRender,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, expand, Observable, Subscription, throwError, toArray } from 'rxjs';
import { SessaoService } from '../../core/sessao.service';
import { DataPortugalPipe } from '../../shared/data-portugal.pipe';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import {
  MensagemIndividual,
  PaginaConversas,
  PaginaMensagens,
  ResumoConversa,
} from '../../shared/models/comunicacao';
import { PedidoEstado } from '../../shared/pedido-estado';
import { GUID } from '../../shared/validadores';
import { PerfilApiService } from '../perfil/perfil-api.service';
import { ComunicacaoApiService, TAMANHO_PAGINA_MENSAGENS } from './comunicacao-api.service';

/** Intervalo da consulta periódica de mensagens novas, em milissegundos (não há push). */
export const INTERVALO_CONSULTA_MS = 20000;

/** Caracteres da última mensagem mostrados na lista de conversas (o resto fica cortado). */
export const MAX_RESUMO_MENSAGEM = 80;

/**
 * Mensagens individuais (F005, RF-F005-01, 02, 04, 08, 09; o RF-F005-03 foi removido).
 * - Lista paginada das conversas, da mais recente para a mais antiga, com o nome, a data da
 *   última mensagem e o início do texto (até 80 caracteres).
 * - Conversa aberta: as 50 mais recentes; «Mensagens anteriores» pede as de antes da mais antiga
 *   já mostrada (`antesDe`). Uma página com menos de 50 é a última.
 * - Abre a conversa com `?destinatario=<id>` (ligações do detalhe da viagem, do perfil público e
 *   das notificações). Pode-se escrever a qualquer utilizador confirmado.
 * - Sem push: de 20 em 20 s volta a pedir as conversas, em fundo (sem apagar o erro mostrado);
 *   se a última mensagem da conversa aberta mudou (`ultimaMensagemId`) ou se a conversa
 *   aberta não está na página vista, pede as recentes e junta as novas às já mostradas, sem
 *   perder as anteriores.
 * - Depois de cada envio pede também as recentes. Se houver um intervalo por ler, segue o cursor
 *   até alcançar as mensagens já lidas e junta todas por ordem cronológica (RC25-11). A primeira
 *   mensagem a alguém fora da lista relê as conversas (RC25-09).
 * - A conversa aberta e a página da lista ficam no URL (`?destinatario=&pagina=`), e o URL é lido
 *   sempre que muda, também com a página já aberta (RC25-14).
 * - Estados: «A carregar…» até a lista ou a conversa chegarem (RC25-15); as mensagens estão numa
 *   região `aria-live` (as que chegam pela consulta são lidas); enviar vazio diz o que falta junto
 *   do campo; depois de enviar, o foco volta ao campo (RC25-13, RC28-10).
 */
@Component({
  selector: 'app-mensagens-page',
  imports: [DataPortugalPipe, FormsModule],
  template: `<section class="panel">
    <h1>Mensagens individuais</h1>
    @if (erro()) {
      <p role="alert">{{ erro() }}</p>
    }
    <button type="button" (click)="listar()" [disabled]="ocupado()">Atualizar conversas</button>
    <!-- Cada conversa: nome, data da última mensagem e o início do texto (UC-F005-02 passo 2). -->
    @for (c of conversas(); track c.outroUtilizadorId) {
      <p>
        <button
          type="button"
          class="conversa"
          (click)="abrirDaLista(c.outroUtilizadorId, c.outroUtilizadorNome)"
          [attr.aria-current]="c.outroUtilizadorId === destinatario() ? 'true' : null"
        >
          {{ c.outroUtilizadorNome }} · {{ c.ultimaMensagemEm | dataPortugal }}<br />{{
            resumoDaMensagem(c.ultimaMensagem)
          }}
        </button>
      </p>
    } @empty {
      @if (conversasCarregadas()) {
        <p>Sem conversas. Podes iniciar uma a partir do perfil público de um utilizador.</p>
      } @else if (!erro()) {
        <p role="status">A carregar as conversas…</p>
      }
    }
    @if (totalPaginas() > 1) {
      <nav aria-label="Paginação das conversas">
        <button type="button" (click)="mudarPagina(-1)" [disabled]="ocupado() || pagina() <= 1">
          Anterior</button
        ><span> Página {{ pagina() }} de {{ totalPaginas() }} </span
        ><button
          type="button"
          (click)="mudarPagina(1)"
          [disabled]="ocupado() || pagina() >= totalPaginas()"
        >
          Seguinte
        </button>
      </nav>
    }

    @if (destinatario()) {
      <h2>{{ nome() || 'Conversa' }}</h2>
      @if (haAnteriores()) {
        <button type="button" (click)="carregarAnteriores()" [disabled]="ocupado()">
          Mensagens anteriores
        </button>
      }
      <!-- As mensagens que chegam pela consulta periódica são lidas pelo leitor de ecrã. -->
      <div aria-live="polite">
        @for (m of mensagens(); track m.id) {
          <article class="card" [class.minha]="sessao.eUtilizadorAtual(m.remetenteId)">
            <strong>{{ sessao.eUtilizadorAtual(m.remetenteId) ? 'Tu' : nome() }}</strong>
            <p class="texto-livre">{{ m.conteudo }}</p>
            <small>{{ m.enviadoEm | dataPortugal }}</small>
          </article>
        } @empty {
          @if (mensagensCarregadas()) {
            <p>Ainda não há mensagens nesta conversa.</p>
          } @else if (!erro()) {
            <p>A carregar as mensagens…</p>
          }
        }
      </div>
      <form (ngSubmit)="enviar()">
        <!-- O id do campo não pode ser «conteudo»: é o do <main> da moldura (app.ts) e o foco
             iria para lá em vez de vir para o campo (V6-02, V6-04). -->
        <label
          >Mensagem<textarea
            id="texto-mensagem"
            name="conteudo"
            [(ngModel)]="conteudo"
            (ngModelChange)="erroCampo.set('')"
            maxlength="1000"
            aria-describedby="ajuda-mensagem erro-mensagem"
          ></textarea></label
        ><small id="ajuda-mensagem" class="muted"
          >De 1 a 1000 caracteres ({{ conteudo.length }}/1000).</small
        >
        @if (erroCampo()) {
          <p class="field-error" id="erro-mensagem">{{ erroCampo() }}</p>
        }
        <button type="submit" [disabled]="ocupado()">Enviar mensagem</button>
      </form>
    }
  </section>`,
})
export class MensagensPage extends PedidoEstado {
  private readonly api = inject(ComunicacaoApiService);
  private readonly perfis = inject(PerfilApiService);
  readonly sessao = inject(SessaoService);
  private readonly router = inject(Router);
  private readonly rotaAtiva = inject(ActivatedRoute);
  private readonly injector = inject(Injector);
  private readonly elemento = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly cursorAnteriores = signal<string | null>(null);
  private readonly rascunhos = new Map<string, { texto: string }>();
  /** Identifica a abertura atual, mesmo quando se sai e volta ao mesmo destinatário. */
  private abertura = 0;
  private aAbrir = false;
  private consultaRecentes?: Subscription;
  /** Último id da página mais recente confirmada pela API (RF-F005-09). */
  private ultimaLida: string | null = null;
  /** Verdadeiro se o URL anterior tinha `destinatario`: ao deixar de o ter, a conversa fecha. */
  private urlTinhaConversa = false;

  readonly conversas = signal<ResumoConversa[]>([]);
  readonly pagina = signal(1);
  readonly totalPaginas = signal(1);
  readonly mensagens = signal<MensagemIndividual[]>([]);
  /** Verdadeiro enquanto houver um cursor para pedir mensagens mais antigas. */
  readonly haAnteriores = computed(() => this.cursorAnteriores() !== null);
  readonly destinatario = signal('');
  readonly nome = signal('');
  /** Verdadeiro depois de a lista de conversas chegar pelo menos uma vez (RC25-15). */
  readonly conversasCarregadas = signal(false);
  /** Verdadeiro depois de chegarem as mensagens da conversa aberta (RC25-15). */
  readonly mensagensCarregadas = signal(false);
  /** Erro do campo antes de pedir à API (mensagem vazia); vazio se não houver. */
  readonly erroCampo = signal('');
  /** Texto por enviar ao destinatário atual (RF-F005-01). */
  get conteudo() {
    return this.rascunhos.get(this.destinatario())?.texto ?? '';
  }

  set conteudo(texto: string) {
    if (texto) this.rascunhos.set(this.destinatario(), { texto });
    else this.rascunhos.delete(this.destinatario());
  }

  constructor() {
    super();
    // O URL manda na página da lista e na conversa aberta (RC25-14).
    this.rotaAtiva.queryParamMap
      .pipe(takeUntilDestroyed())
      .subscribe((parametros) => this.aplicarUrl(parametros));
    // Consulta periódica; o intervalo termina quando a página sai.
    const consulta = setInterval(() => this.consultarPeriodicamente(), INTERVALO_CONSULTA_MS);
    this.destruir.onDestroy(() => clearInterval(consulta));
  }

  /**
   * Lê do URL a página da lista e a conversa a abrir. Pede a lista na primeira vez e quando a
   * página muda; abre a conversa quando o `destinatario` muda (por exemplo, uma notificação com a
   * página já aberta) e fecha-a quando sai do URL («Recuar»). Uma página inválida vale 1; um
   * `destinatario` mal formado é ignorado.
   */
  private aplicarUrl(parametros: ParamMap) {
    const numero = Number(parametros.get('pagina'));
    const pagina = Number.isInteger(numero) && numero >= 1 ? numero : 1;
    if (pagina !== this.pagina() || !this.conversasCarregadas()) {
      this.pagina.set(pagina);
      this.listar();
    }
    const id = parametros.get('destinatario');
    if (id && GUID.test(id)) {
      const destinatario = id.toLowerCase();
      if (destinatario !== this.destinatario()) this.abrirPorId(destinatario);
    }
    if (!id && this.urlTinhaConversa) this.fecharConversa();
    this.urlTinhaConversa = id !== null;
  }

  /** Fecha a conversa aberta, guardando o rascunho para a próxima abertura. */
  private fecharConversa() {
    this.abertura++;
    this.aAbrir = false;
    this.consultaRecentes?.unsubscribe();
    this.ultimaLida = null;
    this.cursorAnteriores.set(null);
    this.destinatario.set('');
    this.nome.set('');
    this.mensagens.set([]);
    this.mensagensCarregadas.set(false);
    this.erroCampo.set('');
  }

  /** Pede a página atual das conversas e verifica se a conversa aberta tem mensagens novas. */
  listar() {
    this.executar(this.api.conversas(this.pagina()), (resposta) => this.mostrarConversas(resposta));
  }

  /**
   * Consulta periódica: o mesmo pedido, mas sem «ocupado» nem apagar o erro. Se a conversa
   * aberta não está na página vista (uma mensagem nova fá-la subir para a página 1), a lista
   * não diz se há mensagens novas: pede as recentes dessa conversa na mesma.
   */
  private consultarPeriodicamente() {
    this.consultarEmFundo(this.api.conversas(this.pagina()), (resposta) => {
      if (resposta.pagina !== this.pagina()) return;
      this.mostrarConversas(resposta);
      const id = this.destinatario();
      const naPagina = resposta.conversas.some((c) => c.outroUtilizadorId === id);
      if (id && !naPagina) this.pedirRecentes(id);
    });
  }

  /** Mostra a página das conversas e verifica se a conversa aberta tem mensagens novas. */
  private mostrarConversas(resposta: PaginaConversas) {
    if (resposta.pagina !== this.pagina()) return;
    this.conversas.set(resposta.conversas);
    this.conversasCarregadas.set(true);
    this.totalPaginas.set(Math.max(1, Math.ceil(resposta.total / resposta.tamanho)));
    this.atualizarConversaAberta(resposta.conversas);
  }

  /**
   * Texto da última mensagem para a lista de conversas: até 80 caracteres e, se for maior,
   * cortado com «…». A mensagem pode ter até 1000 caracteres; inteira, enchia o ecrã.
   */
  resumoDaMensagem(texto: string) {
    if (texto.length <= MAX_RESUMO_MENSAGEM) return texto;
    return texto.slice(0, MAX_RESUMO_MENSAGEM).trimEnd() + '…';
  }

  /** Muda de página na lista das conversas (+1 ou -1): muda o URL, que volta a pedir a lista. */
  mudarPagina(passo: number) {
    this.mudarUrl({ pagina: this.pagina() + passo });
  }

  /** Abre uma conversa da lista e põe-na no URL, para recarregar não a fechar (RC25-14). */
  abrirDaLista(id: string, nome: string) {
    const destinatario = id.toLowerCase();
    if (!this.abrir(destinatario, nome)) return;
    this.mudarUrl({ destinatario });
  }

  /** Muda parâmetros do URL, mantendo os outros. */
  private mudarUrl(parametros: { pagina?: number; destinatario?: string }) {
    void this.router.navigate([], {
      relativeTo: this.rotaAtiva,
      queryParams: parametros,
      queryParamsHandling: 'merge',
    });
  }

  /**
   * Se a conversa aberta aparece na lista com outra última mensagem (ou ainda sem mensagens
   * mostradas), pede as recentes e acrescenta as que faltam, sem perder as anteriores.
   */
  private atualizarConversaAberta(conversas: ResumoConversa[]) {
    const id = this.destinatario();
    const aberta = conversas.find((c) => c.outroUtilizadorId === id);
    if (!aberta || this.ultimaLida === aberta.ultimaMensagemId) return;
    this.pedirRecentes(id);
  }

  /**
   * Pede as recentes de `id` em fundo. Percorre as páginas até à última mensagem lida ou ao
   * fim do histórico, se a conversa estava vazia. Só junta as páginas quando a leitura está
   * completa, para que uma falha possa ser repetida a partir da mesma mensagem (RF-F005-09).
   */
  private pedirRecentes(id: string) {
    if (this.sessao.eUtilizadorAtual(id)) return;
    if (this.aAbrir || (this.consultaRecentes && !this.consultaRecentes.closed)) return;
    const ancora = this.ultimaLida;
    const lida = this.mensagensCarregadas();
    const cursores = new Set<string>();
    this.consultaRecentes = this.api
      .mensagens(id)
      .pipe(
        expand((pagina: PaginaMensagens) => {
          const cursor = this.cursorDaPagina(pagina);
          if (!lida || !cursor || pagina.some((m) => m.id === ancora)) return EMPTY;
          if (cursores.has(cursor)) {
            return throwError(() => new Error('Cursor de mensagens repetido.'));
          }
          cursores.add(cursor);
          return this.api.mensagens(id, cursor);
        }),
        toArray(),
        takeUntilDestroyed(this.destruir),
      )
      .subscribe({
        next: (paginas) => {
          const [recentes] = paginas;
          if (!lida) {
            this.mostrarPaginaInicial(recentes);
            return;
          }
          const novas = paginas.reverse().flat();
          this.mensagens.update((atuais) => this.juntarMensagens(atuais, novas));
          this.ultimaLida = recentes.at(-1)?.id ?? ancora;
        },
        error: () => undefined, // A próxima consulta volta a tentar.
      });
  }

  /** Devolve o `antesDe` indicado pela API para uma página cheia, ou `null` no fim (RF-F005-09). */
  private cursorDaPagina(pagina: PaginaMensagens) {
    return pagina.length === TAMANHO_PAGINA_MENSAGENS ? pagina[0].id : null;
  }

  /**
   * Junta duas listas de mensagens sem repetidos (pelo `id`) e devolve-as por ordem cronológica
   * de `enviadoEm` (RF-F005-09). Compara as datas como instantes e não como texto: a API corta
   * os zeros finais das frações de segundo. Para instantes iguais, conserva a ordem da API
   * nas mensagens que vieram na mesma página.
   */
  private juntarMensagens(atuais: MensagemIndividual[], novas: MensagemIndividual[]) {
    const porId = new Map(atuais.map((m) => [m.id, m]));
    for (const mensagem of novas) {
      porId.delete(mensagem.id);
      porId.set(mensagem.id, mensagem);
    }
    // Date.parse só conserva milissegundos; a API pode enviar sete casas decimais.
    const fracao = (data: string) => (data.match(/\.(\d+)/)?.[1] ?? '').padEnd(7, '0');
    return [...porId.values()].sort(
      (a, b) =>
        Date.parse(a.enviadoEm) - Date.parse(b.enviadoEm) ||
        fracao(a.enviadoEm).localeCompare(fracao(b.enviadoEm)),
    );
  }

  /** Abre uma conversa e devolve verdadeiro se a abertura for permitida (RF-F005-09). */
  private abrir(id: string, nome: string) {
    if (this.sessao.eUtilizadorAtual(id)) {
      this.erro.set('Não podes consultar uma conversa contigo próprio.');
      return false;
    }
    if (this.destinatario() === id) return true;
    this.fecharConversa();
    const abertura = this.abertura;
    this.destinatario.set(id);
    this.nome.set(nome);
    this.aAbrir = true;
    this.executar(
      this.pedidoDaAbertura(this.api.mensagens(id), abertura),
      (lista) => {
        if (abertura !== this.abertura) return;
        this.aAbrir = false;
        this.mostrarPaginaInicial(lista);
      },
      () => {
        if (abertura === this.abertura) this.aAbrir = false;
      },
    );
    return true;
  }

  /** Mostra a primeira página lida e guarda os ids usados nas próximas consultas (RF-F005-09). */
  private mostrarPaginaInicial(lista: PaginaMensagens) {
    // Um envio pode já estar visível após uma falha na abertura.
    this.mensagens.update((atuais) => this.juntarMensagens(atuais, lista));
    this.ultimaLida = lista.at(-1)?.id ?? null;
    this.cursorAnteriores.set(this.cursorDaPagina(lista));
    this.mensagensCarregadas.set(true);
  }

  /** Abre a conversa vinda de uma ligação: o nome vem do perfil público (404 se não confirmado). */
  private abrirPorId(id: string) {
    if (!this.abrir(id, '')) {
      this.fecharConversa();
      // Pelo endereço direto, mantém o formulário para mostrar também a recusa ao enviar.
      this.destinatario.set(id);
      return;
    }
    const abertura = this.abertura;
    this.executar(this.pedidoDaAbertura(this.perfis.obterPublico(id), abertura), (perfil) => {
      if (abertura === this.abertura) this.nome.set(perfil.nome);
    });
  }

  /** Devolve o pedido com os erros limitados à abertura que o iniciou. */
  private pedidoDaAbertura<T>(pedido: Observable<T>, abertura: number) {
    return pedido.pipe(
      catchError((erro: unknown) => (abertura === this.abertura ? throwError(() => erro) : EMPTY)),
    );
  }

  /**
   * Pede as 50 mensagens anteriores à mais antiga já mostrada e põe-nas no início. Se, antes da
   * resposta, o utilizador abriu outra conversa, a resposta é ignorada: são mensagens da
   * conversa anterior e não podem aparecer na nova.
   */
  carregarAnteriores() {
    const cursor = this.cursorAnteriores();
    if (!cursor) return;
    const id = this.destinatario();
    const abertura = this.abertura;
    this.executar(this.pedidoDaAbertura(this.api.mensagens(id, cursor), abertura), (lista) => {
      if (abertura !== this.abertura || cursor !== this.cursorAnteriores()) return;
      const seguinte = this.cursorDaPagina(lista);
      if (seguinte === cursor) {
        this.erro.set('Cursor de mensagens repetido.');
        return;
      }
      if (lista.length) this.manterPosicaoAoCarregarAnteriores();
      this.mensagens.update((atuais) => this.juntarMensagens(lista, atuais));
      this.cursorAnteriores.set(seguinte);
    });
  }

  /** Mantém o primeiro artigo visível à mesma altura depois de inserir as anteriores. */
  private manterPosicaoAoCarregarAnteriores() {
    const artigos = this.elemento.nativeElement.querySelectorAll<HTMLElement>('article');
    const visivel = Array.from(artigos).find((artigo) => {
      const limites = artigo.getBoundingClientRect();
      return limites.bottom > 0 && limites.top < window.innerHeight;
    });
    if (!visivel) return;
    const topo = visivel.getBoundingClientRect().top;
    afterNextRender(
      () => {
        if (!visivel.isConnected) return;
        const diferenca = visivel.getBoundingClientRect().top - topo;
        if (diferenca) window.scrollBy(0, diferenca);
      },
      { injector: this.injector },
    );
  }

  /**
   * Envia a mensagem (1 a 1000 caracteres), mostra-a logo e depois pede as recentes, para que
   * apareçam também as que o outro enviou desde a última consulta, pela ordem certa.
   * Se, antes da resposta, o utilizador abriu outra conversa, a mensagem fica enviada mas não
   * entra na lista da conversa nova (pertence à anterior).
   */
  enviar() {
    const id = this.destinatario();
    if (!id) return;
    if (this.sessao.eUtilizadorAtual(id)) {
      this.erro.set('Não podes enviar mensagens para ti próprio.');
      return;
    }
    const rascunho = this.rascunhos.get(id);
    const texto = rascunho?.texto.trim();
    if (!texto) {
      this.erroCampo.set('Escreve a mensagem.');
      focarDepoisDeDesenhar(this.injector, 'texto-mensagem');
      return;
    }
    if (texto.length > 1000) return;
    const abertura = this.abertura;
    this.executarAcao(
      this.pedidoDaAbertura(this.api.enviarMensagem(id, texto), abertura),
      (mensagem) => {
        if (this.rascunhos.get(id) === rascunho) this.rascunhos.delete(id);
        if (this.abertura !== abertura) return;
        this.mensagens.update((atuais) => this.juntarMensagens(atuais, [mensagem]));
        // Recomeça a partir de uma página pedida depois de a mensagem estar gravada.
        this.consultaRecentes?.unsubscribe();
        this.pedirRecentes(id);
        this.relerConversasSeFaltar(id);
        focarDepoisDeDesenhar(this.injector, 'texto-mensagem');
      },
    );
  }

  /**
   * Primeira mensagem a alguém (conversa aberta por `?destinatario=`): a conversa ainda não está
   * na lista, que é relida logo em fundo, em vez de esperar pela consulta seguinte (RC25-09).
   */
  private relerConversasSeFaltar(id: string) {
    if (this.conversas().some((c) => c.outroUtilizadorId === id)) return;
    this.consultarEmFundo(this.api.conversas(this.pagina()), (resposta) =>
      this.mostrarConversas(resposta),
    );
  }
}
