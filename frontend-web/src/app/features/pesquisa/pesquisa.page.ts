import { Component, computed, DestroyRef, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Params, Router, RouterLink } from '@angular/router';
import { finalize, Subscription } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import {
  formatarDia,
  formatarHora,
  formatarRota,
  paraCamposPortugal,
  textoLugaresDisponiveis,
  textoPontosAdicionais,
} from '../../shared/datas';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { textoClassificacao } from '../../shared/classificacao';
import { LinhaViagemComponent } from '../../shared/linha-viagem.component';
import { FiltroPesquisa, ViagemEncontrada } from '../../shared/models/pesquisa';
import { PesquisaApi, TAMANHO_PAGINA } from './pesquisa-api';

/** Campos do filtro, pela ordem do formulário; são também os nomes dos parâmetros do URL. */
const CAMPOS_FILTRO = ['origem', 'destino', 'data', 'hora'] as const;

/** Viagens de um mesmo dia (hora de Portugal), com o cabeçalho a mostrar. */
interface ViagensDoDia {
  /** Dia em `AAAA-MM-DD`, que identifica o grupo. */
  data: string;
  /** Cabeçalho por extenso, por exemplo «Segunda-feira, 30 de novembro». */
  titulo: string;
  viagens: ViagemEncontrada[];
}

/**
 * Agrupa as viagens por dia de partida, em hora de Portugal.
 * Recebe: as viagens já ordenadas por partida (é a ordem da API). Devolve: um grupo por dia, pela
 * mesma ordem; basta comparar cada viagem com o último grupo, porque o mesmo dia vem seguido.
 */
function agruparPorDia(viagens: ViagemEncontrada[]): ViagensDoDia[] {
  const grupos: ViagensDoDia[] = [];
  for (const viagem of viagens) {
    const data = paraCamposPortugal(viagem.partidaEm).data;
    const ultimo = grupos.at(-1);
    if (ultimo?.data === data) {
      ultimo.viagens.push(viagem);
    } else {
      grupos.push({ data, titulo: formatarDia(viagem.partidaEm), viagens: [viagem] });
    }
  }
  return grupos;
}

/** Parâmetros do URL de uma pesquisa: só os filtros preenchidos (sem espaços nas pontas) e a página. */
function parametrosDaPesquisa(filtro: FiltroPesquisa, pagina: number): Params {
  const parametros: Params = { pagina };
  for (const campo of CAMPOS_FILTRO) {
    const valor = filtro[campo].trim();
    if (valor) parametros[campo] = valor;
  }
  return parametros;
}

/**
 * Pesquisa de viagens (F003): filtros por origem, destino, data e hora mínima, resultados
 * paginados e ligação para o detalhe de cada viagem. Cada resultado mostra também os pontos
 * adicionais (RF-F003-03) e a ligação ao perfil do condutor (RF-F003-04).
 * Desenho A: os resultados vêm agrupados por dia (cabeçalho por extenso) e cada linha tem a hora
 * e a origem e o destino numa linha com dois nós (`LinhaViagemComponent`).
 * Os filtros e a página ficam no URL (`?origem=Porto&pagina=2`, RC23-10): recarregar ou voltar
 * do detalhe repõe os resultados. Sem `pagina` no URL ainda não se pesquisou. Depois de mudar de
 * página, o foco vai para o título, porque os botões saem do ecrã durante o carregamento.
 */
@Component({
  selector: 'app-pesquisa-page',
  imports: [FormsModule, RouterLink, LinhaViagemComponent],
  template: `<section class="panel panel-largo">
    <h1 id="titulo-pesquisa" tabindex="-1">Encontrar viagem</h1>
    <!-- No ecrã largo os filtros ficam numa linha; no estreito, uns por baixo dos outros. -->
    <form class="filtros" (ngSubmit)="pesquisar()">
      <label
        >Origem<input
          id="origem"
          name="origem"
          [(ngModel)]="filtro.origem"
          maxlength="200"
          autocomplete="off"
      /></label>
      <label
        >Destino<input
          id="destino"
          name="destino"
          [(ngModel)]="filtro.destino"
          maxlength="200"
          autocomplete="off"
      /></label>
      <label>Data<input id="data" name="data" type="date" [(ngModel)]="filtro.data" /></label>
      <label
        >A partir das<input id="hora" name="hora" type="time" [(ngModel)]="filtro.hora"
      /></label>
      <!-- Ação principal do ecrã: botão escuro (desenho A, decisão do Vítor de 30/11). -->
      <button type="submit" class="primary" [disabled]="aCarregar()">
        {{ aCarregar() ? 'A pesquisar…' : 'Pesquisar' }}
      </button>
    </form>

    @if (aCarregar()) {
      <p role="status">A pesquisar viagens…</p>
    } @else if (erro()) {
      <p role="alert">{{ erro() }}</p>
    } @else if (pesquisou()) {
      @if (viagens().length) {
        <div class="resumo">
          <p role="status">
            {{ total() }} {{ total() === 1 ? 'viagem encontrada' : 'viagens encontradas' }}
          </p>
          <!-- RNF-FIA-04: as horas da lista são de Portugal, seja qual for o fuso do browser. -->
          <span class="muted">Hora de Portugal continental</span>
        </div>
        <!-- A API devolve as viagens por ordem de partida: cada dia é um bloco seguido. -->
        <div class="resultados">
          @for (grupo of dias(); track grupo.data) {
            <h2 class="dia">{{ grupo.titulo }}</h2>
            <ul>
              @for (viagem of grupo.viagens; track viagem.id) {
                <li class="viagem">
                  <h3>
                    <!-- A ligação ocupa a linha toda (styles.css, .abrir-viagem::after). Os filtros
                         vão no estado da navegação: «Voltar à pesquisa» repõe-nos. -->
                    <a
                      class="abrir-viagem"
                      [routerLink]="['/pesquisa', viagem.id]"
                      [state]="{ pesquisa: parametrosUrl() }"
                    >
                      <span class="hora">{{ hora(viagem) }}</span>
                      <app-linha-viagem [origem]="viagem.origem" [destino]="viagem.destino" />
                    </a>
                  </h3>
                  <div class="muted">
                    <!-- RF-F003-04: o nome do condutor leva ao perfil público dele; fica fora da
                         ligação ao detalhe e por cima da área de clique dela. -->
                    <p>
                      Condutor:
                      @if (viagem.condutor; as condutor) {
                        <a class="perfil" [routerLink]="['/utilizadores', condutor.id]">{{
                          condutor.nome
                        }}</a>
                      } @else {
                        indisponível
                      }
                      · {{ classificacao(viagem.condutor) }}
                    </p>
                    @if (rota(viagem); as texto) {
                      <p>{{ texto }}</p>
                    }
                  </div>
                  <div class="lugares">
                    <p>{{ lugares(viagem.lugaresDisponiveis) }}</p>
                    <!-- RF-F003-03: pontos adicionais da rota (recolhas e saídas aceites). -->
                    <p class="muted">{{ pontos(viagem.pontosAdicionais) }}</p>
                  </div>
                </li>
              }
            </ul>
          }
        </div>
        @if (total() > tamanhoPagina) {
          <nav aria-label="Paginação">
            <button type="button" (click)="irParaPagina(pagina() - 1)" [disabled]="pagina() <= 1">
              Anterior
            </button>
            <span>Página {{ pagina() }}</span>
            <button
              type="button"
              (click)="irParaPagina(pagina() + 1)"
              [disabled]="pagina() * tamanhoPagina >= total()"
            >
              Seguinte
            </button>
          </nav>
        }
      } @else {
        <!-- UC-F003-01 E2: sem resultados, sugere mudar os filtros (só se houver filtros). -->
        <p role="status">{{ textoSemResultados() }}</p>
      }
    }
  </section>`,
})
export class PesquisaPage {
  private readonly api = inject(PesquisaApi);
  private readonly router = inject(Router);
  private readonly rotaAtiva = inject(ActivatedRoute);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  readonly tamanhoPagina = TAMANHO_PAGINA;
  readonly classificacao = textoClassificacao;
  readonly pontos = textoPontosAdicionais;
  readonly lugares = textoLugaresDisponiveis;

  /** Filtros escritos no formulário. */
  readonly filtro: FiltroPesquisa = { origem: '', destino: '', data: '', hora: '' };
  /** Filtros da última pesquisa (lidos do URL): a paginação usa estes, não o que está escrito. */
  private filtroAplicado: FiltroPesquisa = { ...this.filtro };
  /** Depois de «Anterior» ou «Seguinte», o foco vai para o título quando a página chegar. */
  private focarTituloAoCarregar = false;
  /** Pesquisa ainda por responder; uma pesquisa nova cancela-a. */
  private pedidoEmCurso?: Subscription;

  readonly viagens = signal<ViagemEncontrada[]>([]);
  /** As viagens da página agrupadas por dia, para os cabeçalhos da lista. */
  readonly dias = computed(() => agruparPorDia(this.viagens()));
  readonly total = signal(0);
  readonly pagina = signal(1);
  readonly aCarregar = signal(false);
  readonly erro = signal('');
  readonly pesquisou = signal(false);

  constructor() {
    // O URL manda: cada mudança dos parâmetros (pesquisar, mudar de página, voltar) pesquisa.
    this.rotaAtiva.queryParamMap
      .pipe(takeUntilDestroyed())
      .subscribe((parametros) => this.aplicarUrl(parametros));
  }

  /** Submissão do formulário: põe os filtros no URL, na primeira página. */
  pesquisar() {
    this.mudarUrl({ ...this.filtro }, 1);
  }

  /** «Anterior» ou «Seguinte»: muda só a página do URL, com os filtros já aplicados. */
  irParaPagina(pagina: number) {
    this.focarTituloAoCarregar = true;
    this.mudarUrl(this.filtroAplicado, pagina);
  }

  /** Parâmetros do URL da pesquisa mostrada, para o detalhe poder voltar a ela. */
  parametrosUrl(): Params {
    return parametrosDaPesquisa(this.filtroAplicado, this.pagina());
  }

  /** Texto do estado vazio: com filtros, sugere mudá-los (UC-F003-01 E2). */
  textoSemResultados() {
    const temFiltros = CAMPOS_FILTRO.some((campo) => this.filtroAplicado[campo].trim() !== '');
    return temFiltros
      ? 'Nenhuma viagem corresponde aos filtros. Experimenta mudar ou limpar os filtros.'
      : 'Não há viagens disponíveis neste momento.';
  }

  /** Navega para o URL com os filtros e a página indicados (a pesquisa corre em `aplicarUrl`). */
  private mudarUrl(filtro: FiltroPesquisa, pagina: number) {
    const destino = this.router.createUrlTree([], {
      relativeTo: this.rotaAtiva,
      queryParams: parametrosDaPesquisa(filtro, pagina),
    });
    // O mesmo URL não volta a emitir os parâmetros (por exemplo, «Pesquisar» outra vez com os
    // mesmos filtros): nesse caso pesquisa já.
    if (this.router.serializeUrl(destino) === this.router.url) this.carregarPagina(pagina);
    else void this.router.navigateByUrl(destino);
  }

  /**
   * Lê os filtros e a página do URL, copia-os para o formulário e pesquisa. Sem `pagina` no URL
   * (primeira visita ou «Recuar» até `/pesquisa`) não pesquisa e limpa a página. Uma página que não seja um inteiro a partir
   * de 1 vale 1.
   */
  private aplicarUrl(parametros: ParamMap) {
    if (!parametros.has('pagina')) {
      this.limpar();
      return;
    }
    for (const campo of CAMPOS_FILTRO) this.filtro[campo] = parametros.get(campo) ?? '';
    this.filtroAplicado = { ...this.filtro };
    const pagina = Number(parametros.get('pagina'));
    this.carregarPagina(Number.isInteger(pagina) && pagina >= 1 ? pagina : 1);
  }

  /** Volta ao estado de quem ainda não pesquisou: sem pedido em curso, filtros nem resultados. */
  private limpar() {
    this.pedidoEmCurso?.unsubscribe();
    for (const campo of CAMPOS_FILTRO) this.filtro[campo] = '';
    this.filtroAplicado = { ...this.filtro };
    this.viagens.set([]);
    this.total.set(0);
    this.pagina.set(1);
    this.erro.set('');
    this.pesquisou.set(false);
  }

  /**
   * Pede uma página de resultados com os filtros aplicados. Cancela antes o pedido por responder,
   * para uma resposta atrasada não substituir a da página que o URL indica.
   */
  private carregarPagina(pagina: number) {
    this.pedidoEmCurso?.unsubscribe();
    this.aCarregar.set(true);
    this.erro.set('');
    this.pedidoEmCurso = this.api
      .pesquisar(this.filtroAplicado, pagina)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aCarregar.set(false)),
      )
      .subscribe({
        next: (resultado) => {
          this.viagens.set(resultado.viagens);
          this.total.set(resultado.total);
          this.pagina.set(pagina);
          this.pesquisou.set(true);
          if (this.focarTituloAoCarregar) {
            this.focarTituloAoCarregar = false;
            focarDepoisDeDesenhar(this.injector, 'titulo-pesquisa');
          }
        },
        error: (erro: ErroApi) => {
          // A página não mudou: a próxima pesquisa não deve mover o foco.
          this.focarTituloAoCarregar = false;
          this.erro.set(erro.message);
        },
      });
  }

  /** Hora de partida em Portugal («07:40»); o dia já está no cabeçalho do grupo. */
  hora(viagem: ViagemEncontrada) {
    return formatarHora(viagem.partidaEm);
  }

  rota(viagem: ViagemEncontrada) {
    return formatarRota(viagem.distanciaKm, viagem.duracaoMinutos);
  }
}
