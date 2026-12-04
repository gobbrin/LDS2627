import { TipoNotificacao } from './notificacao';
import { PedidoHistorico } from './participacao';

/** Viagem do histórico (`ViagemHistorico`). Como passageiro, traz o estado da participação. */
export interface ViagemHistorico {
  id: string;
  origem: string;
  destino: string;
  partidaEm: string;
  estado: string;
  /** Só nas viagens como condutor; `null` nas viagens como passageiro. */
  lugaresOferecidos: number | null;
  participacaoId: string | null;
  estadoParticipacao: string | null;
}

/** Notificação no histórico (`NotificacaoHistorico`). */
export interface NotificacaoHistorico {
  id: string;
  viagemId: string | null;
  remetenteId: string | null;
  tipo: TipoNotificacao;
  titulo: string;
  conteudo: string;
  criadaEm: string;
  lidaEm: string | null;
}

/** Aviso no histórico. */
export interface AvisoHistorico {
  id: string;
  viagemId: string;
  conteudo: string;
  criadoEm: string;
}

/** Quantos elementos tem cada lista inteira. */
export interface TotaisHistorico {
  viagensComoCondutor: number;
  viagensComoPassageiro: number;
  pedidosEfetuados: number;
  pedidosRecebidos: number;
  notificacoes: number;
  avisos: number;
}

/** Uma página de `GET /historico` (`HistoricoResultado`, API v06 §6.5). */
export interface HistoricoResultado {
  pagina: number;
  tamanho: number;
  totais: TotaisHistorico;
  viagensComoCondutor: ViagemHistorico[];
  viagensComoPassageiro: ViagemHistorico[];
  pedidosEfetuados: PedidoHistorico[];
  pedidosRecebidos: PedidoHistorico[];
  notificacoes: NotificacaoHistorico[];
  avisos: AvisoHistorico[];
}

/** Avaliação dada pelo próprio (`AvaliacaoRegistada`). */
export interface AvaliacaoRegistada {
  classificacao: number;
  data: string;
}

/** Viagem concluída em comum com outra pessoa (`GET avaliacoes/utilizadores/{id}/viagem-comum`). */
export interface ViagemEmComum {
  viagemId: string;
}

/** Média e número de avaliações de uma pessoa (`GET avaliacoes/utilizadores/{id}`). */
export interface ResumoAvaliacoes {
  classificacaoMedia: number | null;
  totalAvaliacoes: number;
}
