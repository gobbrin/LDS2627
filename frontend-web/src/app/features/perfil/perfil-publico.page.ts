import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ErroApi } from '../../core/erro-api';
import { SessaoService } from '../../core/sessao.service';
import { ResumoAvaliacoes } from '../../shared/models/historico';
import { PerfilPublico } from '../../shared/models/perfil';
import { AvaliacaoPerfilComponent } from './avaliacao-perfil.component';
import { DadosPerfilComponent } from './dados-perfil.component';
import { PerfilApiService } from './perfil-api.service';

import { GUID } from '../../shared/validadores';
// Consulta pelo identificador do utilizador e mostra os dados públicos do seu perfil (RF-F001-17 e RF-F001-19).
@Component({
  selector: 'app-perfil-publico-page',
  imports: [RouterLink, DadosPerfilComponent, AvaliacaoPerfilComponent],
  template: `<section class="panel">
    <p class="eyebrow">A TUA COMUNIDADE</p>
    <h1>Perfil de utilizador</h1>
    @if (aCarregar()) {
      <p role="status">A carregar o perfil…</p>
    } @else if (perfil(); as p) {
      <div class="profile-heading">
        <span class="avatar" aria-hidden="true">{{ p.nome.charAt(0) }}</span>
        <div>
          <h2>{{ p.nome }}</h2>
        </div>
      </div>
      <app-dados-perfil [perfil]="p" />
      <!-- F005: mensagem individual a qualquer utilizador confirmado (não a si próprio). -->
      @if (!sessao.eUtilizadorAtual(p.id)) {
        <a routerLink="/mensagens" [queryParams]="{ destinatario: p.id }">Enviar mensagem</a>
        <!-- F007: a avaliação própria dada a esta pessoa (nunca no próprio perfil, RF-F007-03). -->
        <app-avaliacao-perfil [avaliadoId]="p.id" (resumoAtualizado)="atualizarResumo($event)" />
      }
    } @else {
      <p role="alert">{{ erro() }}</p>
      @if (naoEncontrado()) {
        <a class="button" routerLink="/inicio">Voltar ao início</a>
      } @else {
        <button type="button" (click)="carregar()">Tentar novamente</button>
      }
    }
  </section>`,
})
export class PerfilPublicoPage {
  private readonly api = inject(PerfilApiService);
  readonly sessao = inject(SessaoService);
  private readonly destroyRef = inject(DestroyRef);
  private id = '';
  private pedido?: Subscription;
  readonly perfil = signal<PerfilPublico | null>(null);
  readonly aCarregar = signal(true);
  readonly erro = signal('');
  readonly naoEncontrado = signal(false);

  constructor() {
    // O Angular reutiliza a página quando só muda o :id.
    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((parametros) => {
        this.id = parametros.get('id') ?? '';
        this.carregar();
      });
  }

  carregar() {
    this.pedido?.unsubscribe();
    this.perfil.set(null);
    this.naoEncontrado.set(false);
    this.aCarregar.set(true);
    // Um identificador mal formado nunca existe; o ApiClient recusaria o caminho.
    if (!GUID.test(this.id)) {
      this.naoEncontrado.set(true);
      this.erro.set('Perfil não encontrado.');
      this.aCarregar.set(false);
      return;
    }
    this.pedido = this.api
      .obterPublico(this.id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (p) => {
          this.perfil.set(p);
          this.aCarregar.set(false);
        },
        error: (erro: ErroApi) => {
          // 404: utilizador inexistente ou por confirmar, ou identificador mal formado (UC-F001-10 E1).
          this.naoEncontrado.set(erro.status === 404);
          this.erro.set(erro.status === 404 ? 'Perfil não encontrado.' : erro.message);
          this.aCarregar.set(false);
        },
      });
  }

  /**
   * Depois de o utilizador criar ou alterar a avaliação, mostra a nova média e o novo número sem
   * recarregar o perfil (RF-F007-09).
   */
  atualizarResumo(resumo: ResumoAvaliacoes) {
    const perfil = this.perfil();
    if (!perfil) return;
    this.perfil.set({
      ...perfil,
      classificacaoMedia: resumo.classificacaoMedia,
      totalAvaliacoes: resumo.totalAvaliacoes,
    });
  }
}
