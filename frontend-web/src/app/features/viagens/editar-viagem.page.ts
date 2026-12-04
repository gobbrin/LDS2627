import {
  Component,
  computed,
  DestroyRef,
  inject,
  Injector,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize, Subscription } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { ComAlteracoesPorGuardar } from '../../core/guards';
import { NotificacaoUiService } from '../../core/notificacao-ui.service';
import { SessaoService } from '../../core/sessao.service';
import { EstadoBadgeComponent } from '../../shared/estado-badge.component';
import { MapaComponent } from '../../shared/mapa.component';
import { PontosDaRotaComponent } from '../../shared/pontos-da-rota.component';
import { RotaDaViagem } from '../../shared/models/rota';
import { focarDepoisDeDesenhar } from '../../shared/focar';
import { GUID } from '../../shared/validadores';
import { DadosViagem, DetalhesViagem, LocaisDaViagem } from '../../shared/models/viagem';
import { formatarPartida, formatarRota, paraCamposPortugal } from '../../shared/datas';
import { ViagemApiService } from './viagem-api.service';
import { ConcluirViagemComponent } from './concluir-viagem.component';
import { IndisponibilizarViagemComponent } from './indisponibilizar-viagem.component';
import { ValoresViagem, ViagemFormComponent } from './viagem-form.component';

/**
 * Gestão de uma viagem pelo condutor (`/viagens/:id/editar`, F002): estado, alteração dos dados
 * com pré-visualização da nova rota, conclusão manual (depois da partida; UC-F002-05, A1),
 * indisponibilização e ligações para os pedidos e avisos. Sair com alterações por guardar pede
 * confirmação (`podeSair`, guarda `alteracoesPorGuardarGuard`).
 * Lê `GET /viagens/{id}`, que traz os lugares oferecidos e os disponíveis.
 */
@Component({
  selector: 'app-editar-viagem-page',
  imports: [
    RouterLink,
    EstadoBadgeComponent,
    MapaComponent,
    PontosDaRotaComponent,
    ViagemFormComponent,
    IndisponibilizarViagemComponent,
    ConcluirViagemComponent,
  ],
  template: `<section class="panel">
    <p class="eyebrow">AS TUAS VIAGENS</p>
    <h1 id="titulo-viagem" tabindex="-1">Gerir viagem</h1>
    @if (aCarregar()) {
      <p role="status">A carregar a viagem…</p>
    } @else if (viagem(); as v) {
      <dl>
        <div>
          <dt>Estado</dt>
          <dd><app-estado-badge [estado]="v.estado" /></dd>
        </div>
        <div>
          <dt>Percurso</dt>
          <dd>{{ v.origem }} <span aria-hidden="true">→</span> {{ v.destino }}</dd>
        </div>
        <div>
          <dt>Partida</dt>
          <dd>{{ partida(v) }}</dd>
        </div>
        <div>
          <dt>Lugares disponíveis</dt>
          <dd>{{ lugares(v) }}</dd>
        </div>
        @if (rota(v); as textoRota) {
          <div>
            <dt>Rota</dt>
            <dd>{{ textoRota }}</dd>
          </div>
        }
      </dl>
      @if (valores(); as inicial) {
        <h2>Alterar dados</h2>
        <app-viagem-form
          textoSubmeter="Guardar alterações"
          textoEmCurso="A guardar…"
          [inicial]="inicial"
          [ocupados]="ocupados()"
          [aGuardar]="aGuardar()"
          [erro]="erro()"
          [podeSimular]="true"
          [aSimular]="aSimular()"
          (submetido)="guardar($event)"
          (simular)="simular($event)"
          (locaisAlterados)="limparSimulacao()"
        />
        @if (erroSimulacao()) {
          <p class="field-error" role="alert">{{ erroSimulacao() }}</p>
        }
        @if (rotaSimulada(); as r) {
          <section aria-labelledby="titulo-nova-rota">
            <h2 id="titulo-nova-rota">Nova rota (por guardar)</h2>
            <p>{{ resumoSimulacao(r) }}</p>
            <app-mapa
              [pontos]="r.pontosOrdenados"
              [geometria]="r.geometria"
              [aproximada]="r.geometriaAproximada"
            />
            <app-pontos-rota [pontos]="r.pontosOrdenados" />
          </section>
        }
      } @else {
        <p class="muted">Esta viagem já não pode ser alterada.</p>
        @if (erro()) {
          <p class="field-error" role="alert">{{ erro() }}</p>
        }
      }
      @if (podeConcluir(v)) {
        <app-concluir-viagem
          [viagemId]="v.id"
          (concluida)="concluida()"
          (conflito)="conflito($event)"
        />
      }
      @if (v.estado === 'Ativa') {
        <app-indisponibilizar-viagem
          [viagemId]="v.id"
          (indisponibilizada)="indisponibilizada()"
          (conflito)="conflito($event)"
        />
      }
      <p class="acoes">
        <a [routerLink]="['/participacoes', v.id]">Pedidos e passageiros</a
        ><a [routerLink]="['/avisos', v.id]">Avisos</a
        ><a routerLink="/viagens" [queryParams]="voltar()">Voltar às minhas viagens</a>
      </p>
    } @else {
      <p role="alert">{{ erroCarregar() }}</p>
      @if (podeRepetir()) {
        <button type="button" (click)="carregar()">Tentar novamente</button>
      } @else {
        <a class="button" routerLink="/viagens" [queryParams]="voltar()"
          >Voltar às minhas viagens</a
        >
      }
    }
  </section>`,
})
export class EditarViagemPage implements ComAlteracoesPorGuardar {
  private readonly api = inject(ViagemApiService);
  private readonly ui = inject(NotificacaoUiService);
  private readonly sessao = inject(SessaoService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private id = '';
  private pedido?: Subscription;
  /** Página da lista de onde se veio (`?pagina=`), para «Voltar às minhas viagens» (RC22-08). */
  readonly voltar = signal<{ pagina?: string }>({});
  readonly viagem = signal<DetalhesViagem | null>(null);
  readonly aCarregar = signal(true);
  readonly erroCarregar = signal('');
  readonly podeRepetir = signal(false);
  readonly aGuardar = signal(false);
  readonly erro = signal('');
  /** Rota devolvida por `simular-alteracao`: só pré-visualização, nada foi gravado. */
  readonly rotaSimulada = signal<RotaDaViagem | null>(null);
  readonly aSimular = signal(false);
  readonly erroSimulacao = signal('');
  /** Pedido de `simular-alteracao` em curso, para o cancelar se os locais mudarem. */
  private simulacaoEmCurso?: Subscription;
  /** Formulário de alteração (só existe numa viagem alterável). */
  private readonly formulario = viewChild(ViagemFormComponent);

  /** Lugares já ocupados por passageiros aceites: o formulário não deixa descer abaixo deles. */
  readonly ocupados = computed(() => {
    const viagem = this.viagem();
    return viagem ? viagem.lugaresOferecidos - viagem.lugaresDisponiveis : 0;
  });

  /** Só uma viagem ativa e ainda por partir é alterável (RF-F002-07, RF-F002-11). */
  readonly valores = computed<ValoresViagem | null>(() => {
    const viagem = this.viagem();
    if (!viagem || !this.alteravel(viagem)) return null;
    return {
      origem: viagem.origem,
      destino: viagem.destino,
      ...paraCamposPortugal(viagem.partidaEm),
      lugares: viagem.lugaresOferecidos,
    };
  });

  constructor() {
    const rota = inject(ActivatedRoute);
    // A lista valida o número; aqui só se devolve o que veio no endereço.
    rota.queryParamMap.pipe(takeUntilDestroyed()).subscribe((parametros) => {
      const pagina = parametros.get('pagina');
      this.voltar.set(pagina ? { pagina } : {});
    });
    // O Angular reutiliza a página quando só muda o :id.
    rota.paramMap.pipe(takeUntilDestroyed()).subscribe((parametros) => {
      this.id = parametros.get('id') ?? '';
      this.carregar();
    });
  }

  carregar(focarTitulo = false) {
    this.pedido?.unsubscribe();
    this.viagem.set(null);
    this.limparSimulacao();
    this.aCarregar.set(true);
    // Um identificador mal formado nunca existe, e o ApiClient recusaria o caminho codificado.
    if (!GUID.test(this.id)) {
      this.falhar('Viagem não encontrada.', false);
      return;
    }
    this.pedido = this.api
      .consultar(this.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (viagem) => {
          this.aCarregar.set(false);
          // O backend volta a confirmar em cada operação; isto só evita mostrar ações inúteis.
          if (!this.sessao.eUtilizadorAtual(viagem.condutorId)) {
            this.falhar('Só o condutor pode gerir esta viagem.', false);
            return;
          }
          this.viagem.set(viagem);
          if (focarTitulo) focarDepoisDeDesenhar(this.injector, 'titulo-viagem');
        },
        error: (erro: ErroApi) =>
          this.falhar(
            erro.status === 404 ? 'Viagem não encontrada.' : erro.message,
            erro.status !== 404,
          ),
      });
  }

  /** Uma viagem é alterável se está ativa e ainda não partiu (RF-F002-07, RF-F002-11). */
  private alteravel(viagem: DetalhesViagem) {
    return viagem.estado === 'Ativa' && new Date(viagem.partidaEm).getTime() > Date.now();
  }

  partida(viagem: DetalhesViagem) {
    return formatarPartida(viagem.partidaEm);
  }

  rota(viagem: DetalhesViagem) {
    return formatarRota(viagem.distanciaKm, viagem.duracaoMinutos);
  }

  lugares(viagem: DetalhesViagem) {
    return `${viagem.lugaresDisponiveis} de ${viagem.lugaresOferecidos}`;
  }

  guardar(dados: DadosViagem) {
    if (this.aGuardar()) return;
    this.ui.limpar();
    this.erro.set('');
    this.aGuardar.set(true);
    this.api
      .alterar(this.id, dados)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aGuardar.set(false)),
      )
      .subscribe({
        next: () => {
          this.ui.sucesso('Viagem atualizada.');
          this.carregar(true);
        },
        error: (erro: ErroApi) => {
          this.erro.set(erro.message);
          // A viagem mudou entretanto (noutro dispositivo ou por um passageiro aceite).
          if (erro.status === 409) this.carregar(true);
        },
      });
  }

  /**
   * Chamado pela guarda de saída (RC22-09). Sem alterações por guardar, sai logo; com elas,
   * pergunta ao condutor. Devolve `true` para sair e `false` para ficar na página.
   */
  podeSair() {
    if (!this.formulario()?.temAlteracoesPorGuardar()) return true;
    return confirm('Tens alterações por guardar. Queres sair sem guardar?');
  }

  /** A viagem foi indisponibilizada: avisa e volta a ler o estado (RF-F002-09). */
  indisponibilizada() {
    this.erro.set('');
    this.ui.sucesso('Viagem indisponibilizada.');
    this.carregar(true);
  }

  /**
   * Só uma viagem ativa que já partiu se conclui à mão (UC-F002-05, A1; efeito de RF-F002-12 e
   * RF-F004-19); o backend confirma.
   */
  podeConcluir(viagem: DetalhesViagem) {
    return viagem.estado === 'Ativa' && new Date(viagem.partidaEm).getTime() <= Date.now();
  }

  /** A viagem foi concluída: avisa e volta a ler o estado. */
  concluida() {
    this.erro.set('');
    this.ui.sucesso('Viagem concluída.');
    this.carregar(true);
  }

  /** A viagem já não estava ativa (409): mostra a mensagem junto do estado atualizado. */
  conflito(mensagem: string) {
    this.erro.set(mensagem);
    this.carregar(true);
  }

  /**
   * Pede à API a rota com os locais escritos, sem gravar (RF-F002-07, RF-F008-05). Só corre
   * quando o condutor carrega em «Ver nova rota» (os mapas não se chamam ao escrever).
   * Uma falha (422, 502, 503, 504) fica junto da pré-visualização; a hora e os lugares
   * continuam a poder ser guardados.
   */
  simular(locais: LocaisDaViagem) {
    if (this.aSimular()) return;
    this.limparSimulacao();
    this.aSimular.set(true);
    this.simulacaoEmCurso = this.api
      .simularAlteracao(this.id, locais)
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aSimular.set(false)),
      )
      .subscribe({
        next: (rota) => this.rotaSimulada.set(rota),
        error: (erro: ErroApi) => this.erroSimulacao.set(erro.message),
      });
  }

  /**
   * Apaga a pré-visualização (os locais mudaram ou a viagem foi relida). Um cálculo ainda em
   * curso é cancelado: a rota que viria seria a dos locais antigos.
   */
  limparSimulacao() {
    this.simulacaoEmCurso?.unsubscribe();
    this.rotaSimulada.set(null);
    this.erroSimulacao.set('');
  }

  /** Distância, duração e custo indicativo por participante da rota simulada (RF-F008-10). */
  resumoSimulacao(rota: RotaDaViagem) {
    const texto = formatarRota(rota.distanciaTotalKm, rota.duracaoTotalMinutos);
    const custo = rota.estimativaCusto;
    if (!custo) return texto;
    const valor = custo.custoPorParticipante.toLocaleString('pt-PT', {
      style: 'currency',
      currency: custo.moeda,
    });
    return `${texto}. Custo indicativo por participante: ${valor}.`;
  }

  private falhar(mensagem: string, podeRepetir: boolean) {
    this.erroCarregar.set(mensagem);
    this.podeRepetir.set(podeRepetir);
    this.aCarregar.set(false);
  }
}
