import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { ApiClient } from '../../core/api-client';
import {
  AcaoParticipacao,
  ImpactoSimulado,
  PaginaPedidos,
  PassageiroAceite,
  PedidoCriado,
  PedidoPendente,
  PontosDoPedido,
  SimulacaoPedido,
} from '../../shared/models/participacao';

/** Pedidos por página na lista «Os meus pedidos» (a API aceita até 100). */
export const TAMANHO_PAGINA_PEDIDOS = 20;

/**
 * Pedidos à API da participação em viagens (F004, F008). Um método por endpoint.
 * Todos mostram o erro na página (`erroNaPagina`), junto da ação que o causou.
 */
@Injectable({ providedIn: 'root' })
export class ParticipacoesApiService {
  private readonly api = inject(ApiClient);

  /**
   * `GET /historico?pagina=&tamanho=`: uma página dos pedidos do próprio (RF-F004-14).
   * Recebe a página (a partir de 1) e o tamanho (1 a 100; 20 por omissão).
   */
  meusPedidos(pagina: number, tamanho = TAMANHO_PAGINA_PEDIDOS) {
    const params = new HttpParams().set('pagina', pagina).set('tamanho', tamanho);
    return this.api.get<PaginaPedidos>('historico', params, { erroNaPagina: true });
  }

  /** `GET /viagens/{id}/pedidos`: pedidos pendentes da viagem (só o condutor, RF-F004-08). */
  pendentes(viagemId: string) {
    return this.api.get<PedidoPendente[]>(`viagens/${viagemId}/pedidos`, undefined, {
      erroNaPagina: true,
    });
  }

  /**
   * `GET /viagens/{id}/passageiros`: passageiros aceites, com os pontos de cada um
   * (condutor e passageiros aceites, RF-F003-07, P-13). Quem não participa recebe 403.
   */
  passageiros(viagemId: string) {
    return this.api.get<PassageiroAceite[]>(`viagens/${viagemId}/passageiros`, undefined, {
      erroNaPagina: true,
    });
  }

  /** `POST /viagens/{id}/simular-pedido` `{ recolha, destino }`: não grava nada (RF-F004-22). */
  simularPedido(viagemId: string, pontos: PontosDoPedido) {
    return this.api.post<ImpactoSimulado>(`viagens/${viagemId}/simular-pedido`, pontos, {
      erroNaPagina: true,
    });
  }

  /** `POST /pedidos` `{ viagemId, recolha, destino }`: o pedido fica pendente (RF-F004-01). */
  pedir(viagemId: string, pontos: PontosDoPedido) {
    return this.api.post<PedidoCriado>('pedidos', { viagemId, ...pontos }, { erroNaPagina: true });
  }

  /** `POST /viagens/{id}/simulacao` `{ pedidoId }`: o condutor simula a aceitação (RF-F004-09). */
  simularAceitacao(viagemId: string, pedidoId: string) {
    return this.api.post<SimulacaoPedido>(
      `viagens/${viagemId}/simulacao`,
      { pedidoId },
      { erroNaPagina: true },
    );
  }

  /** `POST /participacoes/{id}/{aceitar|rejeitar|cancelar}`, sem corpo (RF-F004-10, 12, 15, 16). */
  decidir(participacaoId: string, acao: AcaoParticipacao) {
    return this.api.post<void>(`participacoes/${participacaoId}/${acao}`, null, {
      erroNaPagina: true,
    });
  }
}
