import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { map, Observable, throwError, timeout } from 'rxjs';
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
/** Evita que uma API sem resposta deixe os ecrãs de comunicação em carregamento indefinido. */
export const PRAZO_RESPOSTA_COMUNICACAO_MS = 15000;
const ERRO_TEMPO_LIMITE =
  'O servidor demorou demasiado a responder. Verifica a ligação e tenta novamente.';

/** Limite de espera para que a página possa apresentar um erro recuperável se a API ficar pendente. */
function limitarEspera<T>(pedido: Observable<T>) {
  return pedido.pipe(
    timeout({
      first: PRAZO_RESPOSTA_COMUNICACAO_MS,
      with: () => throwError(() => new Error(ERRO_TEMPO_LIMITE)),
    }),
  );
}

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
    return limitarEspera(
      this.api.get<unknown>('mensagens/conversas', params, { erroNaPagina: true }),
    ).pipe(map((resposta) => normalizarConversas(resposta, pagina)));
  }

  /**
   * `GET /mensagens/conversa/{outroId}?tamanho=50[&antesDe=]`: as mensagens mais recentes, por
   * ordem cronológica; com `antesDe` (id da mais antiga já mostrada), as anteriores (RF-F005-09).
   */
  mensagens(outroId: string, antesDe?: string) {
    let params = new HttpParams().set('tamanho', TAMANHO_PAGINA_MENSAGENS);
    if (antesDe) params = params.set('antesDe', antesDe);
    return limitarEspera(
      this.api.get<MensagemIndividual[]>(`mensagens/conversa/${outroId}`, params, {
        erroNaPagina: true,
      }),
    );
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

/**
 * Compatibilidade com a API anterior, que devolvia um array completo sem paginação. Atribuir a
 * página pedida evita que o ecrã descarte a resposta e fique permanentemente em «A carregar».
 */
export function normalizarConversas(resposta: unknown, paginaPedida: number): PaginaConversas {
  const pagina = Number.isInteger(paginaPedida) && paginaPedida > 0 ? paginaPedida : 1;
  if (Array.isArray(resposta)) {
    const conversas = resposta.filter(ehResumoConversa);
    if (conversas.length !== resposta.length) {
      throw new Error('A resposta das conversas contém elementos inválidos.');
    }
    return paginarArrayLegado(conversas, pagina);
  }
  if (!ehObjeto(resposta))
    throw new Error('A resposta das conversas não tem um formato reconhecido.');
  return normalizarEnvelopeLegado(resposta, pagina);
}

function ehObjeto(valor: unknown): valor is object {
  return valor !== null && typeof valor === 'object';
}

function ehResumoConversa(valor: unknown): valor is PaginaConversas['conversas'][number] {
  if (!ehObjeto(valor)) return false;
  const conversa = valor as Partial<PaginaConversas['conversas'][number]>;
  return (
    typeof conversa.outroUtilizadorId === 'string' &&
    typeof conversa.outroUtilizadorNome === 'string' &&
    typeof conversa.ultimaMensagem === 'string' &&
    (conversa.ultimaMensagemId === undefined || typeof conversa.ultimaMensagemId === 'string') &&
    (conversa.ultimaMensagemEm === undefined || typeof conversa.ultimaMensagemEm === 'string')
  );
}

function paginarArrayLegado(todas: PaginaConversas['conversas'], pagina: number): PaginaConversas {
  const inicio = (pagina - 1) * TAMANHO_PAGINA_CONVERSAS;
  return {
    total: todas.length,
    pagina,
    tamanho: TAMANHO_PAGINA_CONVERSAS,
    conversas: todas.slice(inicio, inicio + TAMANHO_PAGINA_CONVERSAS),
  };
}

function normalizarEnvelopeLegado(
  objeto: Partial<PaginaConversas>,
  pagina: number,
): PaginaConversas {
  if (!Array.isArray(objeto.conversas)) {
    throw new Error('A resposta das conversas não contém a lista de conversas.');
  }
  if (temMetadadosValidos(objeto)) return objeto as PaginaConversas;

  // Alguns servidores intermédios já envolvem a lista, mas ainda não incluem os metadados.
  const paginaLegada = paginarArrayLegado(objeto.conversas, pagina);
  return {
    ...paginaLegada,
    total:
      typeof objeto.total === 'number' && Number.isInteger(objeto.total)
        ? objeto.total
        : paginaLegada.total,
  };
}

function temMetadadosValidos(objeto: Partial<PaginaConversas>): boolean {
  return (
    Number.isInteger(objeto.total) &&
    Number.isInteger(objeto.pagina) &&
    Number.isInteger(objeto.tamanho) &&
    (objeto.tamanho ?? 0) > 0
  );
}
