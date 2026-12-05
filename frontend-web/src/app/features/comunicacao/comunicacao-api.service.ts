import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { ApiClient } from '../../core/api-client';
import {
  AvisoCriado,
  AvisoDaViagem,
  MensagemIndividual,
  PaginaConversas,
} from '../../shared/models/comunicacao';

/** Conversas por página (a API aceita até 100). */
export const TAMANHO_PAGINA_CONVERSAS = 20;
/** Mensagens pedidas de cada vez numa conversa (omissão da API). */
export const TAMANHO_PAGINA_MENSAGENS = 50;

/**
 * Pedidos à API de comunicação (F005): mensagens 1 para 1 e avisos da viagem.
 * Um método por endpoint; todos mostram o erro na página (`erroNaPagina`).
 */
@Injectable({ providedIn: 'root' })
export class ComunicacaoApiService {
  private readonly api = inject(ApiClient);

  /** `GET /mensagens/conversas?pagina=&tamanho=`: conversas, da mais recente (RF-F005-08). */
  conversas(pagina: number) {
    const params = new HttpParams().set('pagina', pagina).set('tamanho', TAMANHO_PAGINA_CONVERSAS);
    return this.api.get<PaginaConversas>('mensagens/conversas', params, { erroNaPagina: true });
  }

  /**
   * `GET /mensagens/conversa/{outroId}?tamanho=50[&antesDe=]`: as mensagens mais recentes, por
   * ordem cronológica; com `antesDe` (id da mais antiga já mostrada), as anteriores (RF-F005-09).
   */
  mensagens(outroId: string, antesDe?: string) {
    let params = new HttpParams().set('tamanho', TAMANHO_PAGINA_MENSAGENS);
    if (antesDe) params = params.set('antesDe', antesDe);
    return this.api.get<MensagemIndividual[]>(`mensagens/conversa/${outroId}`, params, {
      erroNaPagina: true,
    });
  }

  /** `POST /mensagens` `{ destinatarioId, conteudo }` (RF-F005-01, RF-F005-02). */
  enviarMensagem(destinatarioId: string, conteudo: string) {
    return this.api.post<MensagemIndividual>(
      'mensagens',
      { destinatarioId, conteudo },
      { erroNaPagina: true },
    );
  }

  /** `GET /viagens/{id}/avisos`: avisos da viagem, mais recentes primeiro (RF-F005-06). */
  avisos(viagemId: string) {
    return this.api.get<AvisoDaViagem[]>(`viagens/${viagemId}/avisos`, undefined, {
      erroNaPagina: true,
    });
  }

  /** `POST /viagens/{id}/avisos` `{ conteudo }`: só o condutor publica (RF-F005-05). */
  publicarAviso(viagemId: string, conteudo: string) {
    return this.api.post<AvisoCriado>(
      `viagens/${viagemId}/avisos`,
      { conteudo },
      { erroNaPagina: true },
    );
  }
}
