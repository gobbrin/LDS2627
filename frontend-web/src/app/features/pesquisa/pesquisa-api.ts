import { Injectable, inject } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { ApiClient } from '../../core/api-client';
import { RotaDaViagem } from '../../shared/models/rota';
import { FiltroPesquisa, ResultadoPesquisa } from '../../shared/models/pesquisa';

/** Número de viagens por página na pesquisa (a API aceita até 100). */
export const TAMANHO_PAGINA = 20;

/**
 * Pedidos à API da pesquisa (F003) e da rota de uma viagem (F008). O detalhe da viagem
 * (`GET /viagens/{id}`) é do `ViagemApiService`, para haver um só sítio por endpoint.
 */
@Injectable({ providedIn: 'root' })
export class PesquisaApi {
  private readonly api = inject(ApiClient);

  /** Pesquisa viagens; só envia os filtros preenchidos. */
  pesquisar(filtro: FiltroPesquisa, pagina: number) {
    let params = new HttpParams().set('pagina', pagina).set('tamanho', TAMANHO_PAGINA);
    if (filtro.origem.trim()) params = params.set('origem', filtro.origem.trim());
    if (filtro.destino.trim()) params = params.set('destino', filtro.destino.trim());
    if (filtro.data) params = params.set('data', filtro.data);
    if (filtro.hora) params = params.set('hora', filtro.hora);
    return this.api.get<ResultadoPesquisa>('pesquisa/viagens', params, { erroNaPagina: true });
  }

  /** Rota da viagem, com os pontos que o utilizador pode ver e a linha do mapa. */
  rota(id: string) {
    return this.api.get<RotaDaViagem>(`rotas/viagens/${id}`, undefined, { erroNaPagina: true });
  }
}
