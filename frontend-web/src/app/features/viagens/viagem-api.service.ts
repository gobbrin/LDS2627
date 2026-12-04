import { inject, Injectable } from '@angular/core';
import { HttpParams } from '@angular/common/http';
import { ApiClient } from '../../core/api-client';
import { RotaDaViagem } from '../../shared/models/rota';
import {
  DadosViagem,
  DetalhesViagem,
  LocaisDaViagem,
  PaginaViagensDoCondutor,
  ViagemCriada,
} from '../../shared/models/viagem';

/** Viagens por página em «As minhas viagens» (a API aceita até 100). */
export const TAMANHO_PAGINA_MINHAS = 20;

/**
 * Pedidos à API das viagens do condutor (F002): um método por endpoint. Todos mostram o erro
 * na própria página (`erroNaPagina`), junto do formulário ou da lista. Os `id` chegam já
 * validados como GUID pelas páginas, por isso vão no caminho sem codificação.
 */
@Injectable({ providedIn: 'root' })
export class ViagemApiService {
  private readonly api = inject(ApiClient);

  /** `POST /viagens` (RF-F002-01 a RF-F002-06). Devolve a viagem criada, com a rota se houver. */
  criar(dados: DadosViagem) {
    return this.api.post<ViagemCriada>('viagens', dados, { erroNaPagina: true });
  }

  /**
   * Uma página das viagens ativas do condutor (RF-F002-15). Paginada desde a API v06: recebe a
   * página (a partir de 1) e o tamanho (1 a 100); devolve `{ total, pagina, tamanho, viagens }`.
   */
  listarMinhas(pagina = 1, tamanho = TAMANHO_PAGINA_MINHAS) {
    const params = new HttpParams().set('pagina', pagina).set('tamanho', tamanho);
    return this.api.get<PaginaViagensDoCondutor>('viagens/minhas', params, { erroNaPagina: true });
  }

  /** `GET /viagens/{id}`: detalhe da viagem (404 se não existe ou não a pode ver). */
  consultar(id: string) {
    return this.api.get<DetalhesViagem>(`viagens/${id}`, undefined, {
      erroNaPagina: true,
    });
  }

  /** `PUT /viagens/{id}` (RF-F002-07, RF-F002-08). Responde 204 sem corpo. */
  alterar(id: string, dados: DadosViagem) {
    return this.api.put<void>(`viagens/${id}`, dados, { erroNaPagina: true });
  }

  /**
   * `POST /viagens/{id}/simular-alteracao` (RF-F002-07, RF-F008-05, RF-F008-10): mostra a rota,
   * a distância, a duração e o custo que a viagem teria com estes locais, sem gravar nada.
   * Recebe: o id e `{ origem, destino }`. Devolve: a rota simulada (mesmos campos da rota da
   * viagem). O `PUT` seguinte com os mesmos locais reutiliza-a durante 10 minutos.
   */
  simularAlteracao(id: string, locais: LocaisDaViagem) {
    return this.api.post<RotaDaViagem>(`viagens/${id}/simular-alteracao`, locais, {
      erroNaPagina: true,
    });
  }

  /**
   * `POST /viagens/{id}/concluir`, sem corpo: conclusão à mão (P-04, RF-F002-12); o backend cancela
   * os pedidos pendentes (RF-F004-19). 409 se ainda não partiu.
   */
  concluir(id: string) {
    return this.api.post<void>(`viagens/${id}/concluir`, null, {
      erroNaPagina: true,
    });
  }

  /** `POST /viagens/{id}/indisponibilizar` (RF-F002-09, P-25), sem corpo. Responde 204. */
  indisponibilizar(id: string) {
    return this.api.post<void>(`viagens/${id}/indisponibilizar`, null, {
      erroNaPagina: true,
    });
  }
}
