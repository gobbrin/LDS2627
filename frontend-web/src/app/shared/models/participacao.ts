import { RotaDaViagem } from './rota';

/** Pedido de participação, como vem em `GET /historico` (`PedidoHistorico`). */
export interface PedidoHistorico {
  id: string;
  viagemId: string;
  origem: string;
  destino: string;
  partidaEm: string;
  criadoEm: string;
  /** Pendente, Aceite, Rejeitada ou Cancelada. */
  estado: string;
  pontoRecolha: string | null;
  pontoDestino: string | null;
}

/** Resposta de `POST /pedidos` (201, `PedidoCriado`): o pedido fica `Pendente`. */
export interface PedidoCriado {
  id: string;
  viagemId: string;
  passageiroId: string;
  estado: string;
  recolha: string | null;
  destino: string | null;
  criadoEm: string;
}

/** Pedido pendente de `GET /viagens/{id}/pedidos` (só o condutor). */
export interface PedidoPendente {
  id: string;
  passageiroId: string;
  nome: string;
  recolha: string | null;
  destino: string | null;
  criadoEm: string;
}

/**
 * Passageiro aceite de `GET /viagens/{id}/passageiros` (condutor e passageiros aceites, P-13).
 * Um ponto `null` segue a origem ou o destino da viagem (P-20).
 */
export interface PassageiroAceite {
  id: string | null;
  passageiroId: string;
  nome: string;
  recolha: string | null;
  destino: string | null;
}

/** Pontos de um pedido: corpo de `simular-pedido` e parte do corpo de `POST /pedidos`. */
export interface PontosDoPedido {
  recolha: string | null;
  destino: string | null;
}

/** Números comuns às duas simulações de pedido: rota atual, rota com o pedido e a diferença. */
export interface ImpactoSimulado {
  distanciaOriginalKm: number;
  duracaoOriginalMinutos: number;
  distanciaSimuladaKm: number;
  duracaoSimuladaMinutos: number;
  desvioDistanciaKm: number;
  desvioDuracaoMinutos: number;
  rotaSimulada: RotaDaViagem;
}

/** Simulação do condutor, `POST /viagens/{id}/simulacao` (`SimulacaoPedido`). */
export interface SimulacaoPedido extends ImpactoSimulado {
  pedidoId: string;
  ordemOriginal: string[];
  ordemSimulada: string[];
}

/** Decisões sobre uma participação, todas sem corpo: `POST /participacoes/{id}/{acao}`. */
export type AcaoParticipacao = 'aceitar' | 'rejeitar' | 'cancelar';

/** Só a parte de `GET /historico` que a lista dos meus pedidos usa. */
export interface PaginaPedidos {
  pagina: number;
  tamanho: number;
  totais: { pedidosEfetuados: number };
  pedidosEfetuados: PedidoHistorico[];
}
