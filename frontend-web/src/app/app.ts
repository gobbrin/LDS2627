import { Component, DestroyRef, effect, inject, Injector, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, finalize } from 'rxjs';
import { SessaoService } from './core/sessao.service';
import { NotificacaoUiService } from './core/notificacao-ui.service';
import { AutenticacaoApiService } from './features/autenticacao/autenticacao-api.service';
import { NotificacoesApiService } from './features/notificacoes/notificacoes-api.service';
import { TempoRealService } from './core/tempo-real.service';
import { focarDepoisDeDesenhar } from './shared/focar';

/**
 * Moldura da aplicação: cabeçalho, menu (com sessão), aviso global e a página atual.
 * Valida a sessão guardada ao arrancar, leva à entrada quando a sessão acaba e mostra no menu
 * o número de notificações por ler, atualizado a cada navegação (também a que segue a entrada) e a
 * cada aviso do tempo real (I075). Depois de cada navegação leva o foco para o conteúdo (RC28-06).
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `<a class="skip-link" href="#conteudo" (click)="saltarParaConteudo($event)"
      >Saltar para o conteúdo</a
    >
    <header>
      <a
        class="brand"
        [routerLink]="sessao.autenticado() ? '/inicio' : '/'"
        aria-label="Campus Carpool — início"
        ><span class="brand-mark" aria-hidden="true">cc</span
        ><span>campus<span class="brand-light">carpool</span></span></a
      ><span class="header-note">O teu campus. A nossa comunidade.</span>
    </header>
    <div class="app-layout" [class.signed-in]="sessao.autenticado()">
      @if (sessao.autenticado()) {
        <nav class="sidebar" aria-label="Navegação principal">
          <p class="eyebrow">A TUA COMUNIDADE</p>
          <a routerLink="/inicio" routerLinkActive="active">Início</a
          ><a routerLink="/pesquisa" routerLinkActive="active">Encontrar viagem</a
          ><a routerLink="/viagens" routerLinkActive="active">As minhas viagens</a
          ><a routerLink="/participacoes" routerLinkActive="active">Participações</a
          ><a routerLink="/mensagens" routerLinkActive="active">Mensagens</a
          ><a
            routerLink="/notificacoes"
            routerLinkActive="active"
            [attr.aria-label]="naoLidas() ? 'Notificações, ' + naoLidas() + ' por ler' : null"
            >Notificações
            @if (naoLidas()) {
              <span class="contador" aria-hidden="true">{{ naoLidas() }}</span>
            }</a
          ><a routerLink="/historico" routerLinkActive="active">Histórico</a
          ><a routerLink="/perfil" routerLinkActive="active">Perfil</a
          ><button type="button" (click)="sair()" [disabled]="aSair()">
            {{ aSair() ? 'A terminar…' : 'Terminar sessão' }}
          </button>
        </nav>
      }
      <main id="conteudo" tabindex="-1">
        <!-- As duas regiões vivas existem sempre e só o conteúdo muda: vários leitores de ecrã só
             anunciam regiões que já estavam na página (RC21-23). Sucessos em «status», erros em «alert». -->
        <div role="status">
          @if (ui.mensagem(); as mensagem) {
            @if (mensagem.tipo !== 'erro') {
              <div class="notice">
                <span>{{ mensagem.texto }}</span
                ><button type="button" aria-label="Fechar mensagem" (click)="ui.limpar()">×</button>
              </div>
            }
          }
        </div>
        <div role="alert">
          @if (ui.mensagem(); as mensagem) {
            @if (mensagem.tipo === 'erro') {
              <div class="notice error">
                <span>{{ mensagem.texto }}</span
                ><button type="button" aria-label="Fechar mensagem" (click)="ui.limpar()">×</button>
              </div>
            }
          }
        </div>
        <router-outlet />
      </main>
    </div>
    <footer><span>Campus Carpool</span><span>Uma comunidade. Muitos caminhos.</span></footer>`,
})
export class App {
  readonly sessao = inject(SessaoService);
  readonly ui = inject(NotificacaoUiService);
  private readonly auth = inject(AutenticacaoApiService);
  private readonly notificacoes = inject(NotificacoesApiService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  readonly aSair = signal(false);
  /** Notificações por ler, mostradas no menu; 0 esconde o contador. */
  readonly naoLidas = signal(0);
  private saidaPedida = false;
  constructor() {
    // O serviço de tempo real liga-se ao hub enquanto houver sessão; cada aviso atualiza o contador.
    inject(TempoRealService)
      .alteracoes.pipe(takeUntilDestroyed())
      .subscribe(() => this.contarNaoLidas());
    // Sem hub (proxy sem WebSocket) ou para avisos que não chegam pelo hub (mensagens, alterações
    // de viagem), cada navegação volta a pedir o número: um pedido por página aberta.
    // RC28-06: a partir da segunda navegação, o foco vai para o conteúdo principal, para que o
    // leitor de ecrã leia a página nova (o título do separador não é lido numa SPA) e o foco não
    // fique numa ligação que saiu do ecrã. Na primeira página fica no início, com o «Saltar para
    // o conteúdo». Uma página que depois foque o seu título ou um campo continua a poder fazê-lo.
    let primeiraNavegacao = true;
    this.router.events
      .pipe(
        filter((evento) => evento instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        this.contarNaoLidas();
        if (!primeiraNavegacao) focarDepoisDeDesenhar(this.injector, 'conteudo');
        primeiraNavegacao = false;
      });
    let tinhaSessao = this.sessao.autenticado();
    effect(() => {
      const temSessao = this.sessao.autenticado();
      if (tinhaSessao && !temSessao) {
        // A saída pedida escolhe o destino em sair(); a que expira ou é revogada vai para a entrada.
        if (!this.saidaPedida) void this.router.navigate(['/entrar']);
        this.saidaPedida = false;
      }
      tinhaSessao = temSessao;
      if (!temSessao) this.naoLidas.set(0);
    });
    if (this.sessao.obterToken())
      this.auth
        .validar()
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          error: () => {
            /* O interceptor trata o erro; só 401 invalida a sessão. */
          },
        });
  }
  /** Pede a 1.ª página das notificações com um só elemento: só interessa o total `naoLidas`. */
  private contarNaoLidas() {
    if (!this.sessao.autenticado()) return;
    this.notificacoes
      .listar(1, 1)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (pagina) => this.naoLidas.set(pagina.naoLidas), error: () => undefined });
  }
  /** Leva o foco para o conteúdo principal (ligação «Saltar para o conteúdo»). */
  saltarParaConteudo(evento: Event) {
    // Com <base href="/">, seguir "#conteudo" sairia da página atual.
    evento.preventDefault();
    document.getElementById('conteudo')?.focus();
  }
  /** Termina a sessão (UC-F001-05): revoga o token na API e volta ao ecrã inicial. */
  sair() {
    if (this.aSair()) return;
    this.aSair.set(true);
    this.saidaPedida = true;
    this.auth
      .logout()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.aSair.set(false)),
      )
      // UC-F001-05: ecrã inicial; se a sessão já tinha acabado (A1), ecrã de início de sessão.
      .subscribe((estavaAtiva) => void this.router.navigate([estavaAtiva ? '/' : '/entrar']));
  }
}
