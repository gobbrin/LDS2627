import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, finalize } from 'rxjs';
import { ErroApi } from '../core/erro-api';

/**
 * Estado comum às páginas de participações, comunicação, notificações e histórico (F004 a
 * F009): indica se há pedidos à API em curso, guarda a mensagem de erro e o aviso de sucesso.
 * As ações do utilizador usam `executar`; as consultas em fundo usam `consultarEmFundo`.
 *
 * Cada página estende esta classe e chama `executar` para cada pedido. Os pedidos em curso são
 * contados (e não um simples verdadeiro/falso), para que um pedido feito dentro da resposta de
 * outro não desligue o indicador «ocupado» antes do tempo.
 */
@Directive()
export abstract class PedidoEstado {
  /** Liga as subscrições ao ciclo de vida da página: terminam quando a página sai. */
  protected readonly destruir = inject(DestroyRef);
  private readonly emCurso = signal(0);

  /** Verdadeiro enquanto houver pelo menos um pedido à API por responder. */
  readonly ocupado = computed(() => this.emCurso() > 0);
  /** Mensagem de erro da API (campo `erro`), mostrada tal como vem. */
  readonly erro = signal('');
  /** Mensagem de sucesso para o utilizador (por exemplo «Pedido enviado.»). */
  readonly aviso = signal('');

  /**
   * Faz um pedido à API e, se correr bem, chama `sucesso` com a resposta.
   * Recebe: o pedido (Observable do ApiClient), o que fazer com a resposta e, opcionalmente, o
   * que fazer além disso se falhar (por exemplo um aviso próprio da página); `falha` recebe o
   * erro, para a página poder decidir pelo código HTTP.
   * Em caso de erro, guarda a mensagem em `erro` (o erro anterior é limpo ao começar).
   */
  protected executar<T>(
    pedido: Observable<T>,
    sucesso: (resposta: T) => void,
    falha: (erro: ErroApi) => void = () => undefined,
  ) {
    this.emCurso.update((n) => n + 1);
    this.erro.set('');
    pedido
      .pipe(
        takeUntilDestroyed(this.destruir),
        finalize(() => this.emCurso.update((n) => n - 1)),
      )
      .subscribe({
        next: sucesso,
        error: (erro: ErroApi) => {
          this.erro.set(erro.message);
          falha(erro);
        },
      });
  }

  /**
   * Ação do utilizador que grava alguma coisa (enviar, cancelar, aceitar, marcar como lida,
   * avaliar). Se já houver um pedido em curso, não faz nada: um segundo clique não repete o
   * envio. Limpa o aviso de sucesso anterior e depois faz o pedido com `executar`.
   * As leituras e os pedidos feitos dentro de uma resposta usam `executar` diretamente, porque
   * podem correr em paralelo.
   */
  protected executarAcao<T>(
    pedido: Observable<T>,
    sucesso: (resposta: T) => void,
    falha: (erro: ErroApi) => void = () => undefined,
  ) {
    if (this.ocupado()) return;
    this.aviso.set('');
    this.executar(pedido, sucesso, falha);
  }

  /**
   * Pedido que o utilizador não pediu (consulta periódica, aviso do hub): não liga o «ocupado»
   * nem apaga o erro que o utilizador está a ler. Uma falha é ignorada: o botão «Atualizar»
   * continua disponível.
   */
  protected consultarEmFundo<T>(pedido: Observable<T>, sucesso: (resposta: T) => void) {
    pedido.pipe(takeUntilDestroyed(this.destruir)).subscribe({
      next: sucesso,
      error: () => undefined,
    });
  }
}
