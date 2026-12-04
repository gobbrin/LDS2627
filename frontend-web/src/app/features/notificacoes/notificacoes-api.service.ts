import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { ApiClient } from '../../core/api-client';
import { NotificacoesMarcadas, PaginaNotificacoes } from '../../shared/models/notificacao';

/** Notificações por página (o parâmetro da API chama-se `tamanhoPagina`). */
export const TAMANHO_PAGINA_NOTIFICACOES = 20;

/**
 * Pedidos à API das notificações (F006). Um método por endpoint; todos mostram o erro na
 * página (`erroNaPagina`), sem aviso global.
 */
@Injectable({ providedIn: 'root' })
export class NotificacoesApiService {
  private readonly api = inject(ApiClient);

  /**
   * `GET /notificacoes?pagina=&tamanhoPagina=`: uma página, da mais recente (RF-F006-07).
   * A resposta traz também `naoLidas`, usado no contador do menu.
   */
  listar(pagina: number, tamanhoPagina = TAMANHO_PAGINA_NOTIFICACOES) {
    const params = new HttpParams().set('pagina', pagina).set('tamanhoPagina', tamanhoPagina);
    return this.api.get<PaginaNotificacoes>('notificacoes', params, { erroNaPagina: true });
  }

  /** `PUT /notificacoes/{id}/ler`, sem corpo (RF-F006-19). */
  ler(id: string) {
    return this.api.put<void>(`notificacoes/${id}/ler`, null, { erroNaPagina: true });
  }

  /** `PUT /notificacoes/ler-todas`, sem corpo. Devolve `{ marcadas }`. */
  lerTodas() {
    return this.api.put<NotificacoesMarcadas>('notificacoes/ler-todas', null, {
      erroNaPagina: true,
    });
  }
}
