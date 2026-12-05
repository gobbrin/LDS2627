import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { catchError, of, throwError } from 'rxjs';
import { ApiClient } from '../../core/api-client';
import { ErroApi } from '../../core/erro-api';
import {
  AvaliacaoRegistada,
  HistoricoResultado,
  ResumoAvaliacoes,
  ViagemEmComum,
} from '../../shared/models/historico';

/** Elementos por página em cada uma das seis listas do histórico. */
export const TAMANHO_PAGINA_HISTORICO = 20;

/**
 * Pedidos à API do histórico (F009) e das avaliações (F007). Um método por endpoint; todos
 * mostram o erro na página (`erroNaPagina`).
 */
@Injectable({ providedIn: 'root' })
export class HistoricoApiService {
  private readonly api = inject(ApiClient);

  /** `GET /historico?pagina=&tamanho=`: a mesma página das seis listas (RF-F009-01). */
  pagina(pagina: number) {
    const params = new HttpParams().set('pagina', pagina).set('tamanho', TAMANHO_PAGINA_HISTORICO);
    return this.api.get<HistoricoResultado>('historico', params, { erroNaPagina: true });
  }

  /**
   * `GET /avaliacoes/utilizadores/{id}/minha`: a avaliação que o próprio já deu a esse
   * utilizador. Devolve `null` quando a API responde 404 (ainda não avaliou).
   */
  minhaAvaliacao(avaliadoId: string) {
    return this.api
      .get<AvaliacaoRegistada>(`avaliacoes/utilizadores/${avaliadoId}/minha`, undefined, {
        erroNaPagina: true,
      })
      .pipe(
        catchError((erro: ErroApi) => (erro.status === 404 ? of(null) : throwError(() => erro))),
      );
  }

  /**
   * `GET /avaliacoes/utilizadores/{id}/viagem-comum`: uma viagem concluída em que o próprio e essa
   * pessoa participaram, para criar a avaliação a partir do perfil (UC-F007-01). Devolve `null`
   * quando a API responde 404 (não viajaram juntos numa viagem concluída).
   */
  viagemEmComum(avaliadoId: string) {
    return this.api
      .get<ViagemEmComum>(`avaliacoes/utilizadores/${avaliadoId}/viagem-comum`, undefined, {
        erroNaPagina: true,
      })
      .pipe(
        catchError((erro: ErroApi) => (erro.status === 404 ? of(null) : throwError(() => erro))),
      );
  }

  /** `GET /avaliacoes/utilizadores/{id}`: média e número de avaliações (RF-F007-08 a 10). */
  resumoAvaliacoes(utilizadorId: string) {
    return this.api.get<ResumoAvaliacoes>(`avaliacoes/utilizadores/${utilizadorId}`, undefined, {
      erroNaPagina: true,
    });
  }

  /** `POST /avaliacoes` `{ viagemId, avaliadoId, classificacao }` (RF-F007-01 a 03). */
  avaliar(viagemId: string, avaliadoId: string, classificacao: number) {
    return this.api.post<AvaliacaoRegistada>(
      'avaliacoes',
      { viagemId, avaliadoId, classificacao },
      { erroNaPagina: true },
    );
  }

  /** `PUT /avaliacoes/utilizadores/{id}` `{ classificacao }`: altera a avaliação própria. */
  alterarAvaliacao(avaliadoId: string, classificacao: number) {
    return this.api.put<AvaliacaoRegistada>(
      `avaliacoes/utilizadores/${avaliadoId}`,
      { classificacao },
      { erroNaPagina: true },
    );
  }
}
