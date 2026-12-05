/** Ponto da rota (`PontoDaRota`). `tipo`: Origem, Recolha, DestinoPassageiro ou DestinoViagem. */
export interface PontoDaRota {
  /** Posição na rota, a começar em 0 (a origem). */
  ordem: number;
  tipo: string;
  local: string;
  latitude: number;
  longitude: number;
}

/** Troço entre dois pontos consecutivos da rota (`TrocoDaRota`, RF-F008-04). */
export interface TrocoDaRota {
  deOrdem: number;
  ateOrdem: number;
  distanciaKm: number;
  duracaoMinutos: number;
}

/**
 * Estimativa de custo (`ResultadoEstimativaCusto`, RF-F008-10, RF-F008-11). Vem no detalhe da
 * viagem, na rota e nas simulações. É sempre indicativa: não é um preço.
 */
export interface EstimativaCusto {
  distanciaKm: number;
  precoPorKm: number;
  passageirosAceites: number;
  custoTotalEstimado: number;
  custoPorParticipante: number;
  totalParticipantes: number;
  moeda: string;
  indicativo: boolean;
}

/**
 * Rota de `GET /rotas/viagens/{id}` e de `POST /viagens/{id}/simular-alteracao` (`RotaDaViagem`).
 * A API só devolve os pontos que o utilizador pode ver (RF-F008-09, P-13). `geometria` é a linha
 * do mapa, em pares [latitude, longitude]; `geometriaAproximada` diz que a linha são só retas
 * entre os pontos. Os campos opcionais vêm sempre da API, mas os testes podem omiti-los.
 */
export interface RotaDaViagem {
  viagemId?: string;
  participacoesAceites?: number;
  pontosOrdenados: PontoDaRota[];
  segmentos?: TrocoDaRota[];
  distanciaTotalKm: number;
  duracaoTotalMinutos: number;
  estimativaCusto?: EstimativaCusto;
  geometria: number[][];
  geometriaAproximada: boolean;
}
