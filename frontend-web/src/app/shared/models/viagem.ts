import { EstimativaCusto } from './rota';

/** Estados de uma viagem (P-04), com os nomes devolvidos pela API. */
export type EstadoViagem = 'Ativa' | 'Indisponibilizada' | 'Concluida';

/** Corpo de `POST /viagens` e de `PUT /viagens/{id}`. `partidaEm` em UTC. */
export interface DadosViagem {
  origem: string;
  destino: string;
  partidaEm: string;
  lugares: number;
}

/** Corpo de `POST /viagens/{id}/simular-alteracao`: os locais que o condutor quer testar. */
export interface LocaisDaViagem {
  origem: string;
  destino: string;
}

/** Resposta de `POST /viagens` (201). A rota pode faltar se não foi calculada. */
export interface ViagemCriada {
  id: string;
  origem: string;
  destino: string;
  partidaEm: string;
  lugaresDisponiveis: number;
  distanciaKm: number | null;
  duracaoMinutos: number | null;
}

/** Viagem de `GET /viagens/minhas`, que só devolve as viagens ativas do condutor. */
export interface ViagemDoCondutor {
  id: string;
  origem: string;
  destino: string;
  partidaEm: string;
  lugaresOferecidos: number;
  lugaresDisponiveis: number;
}

/** Página de `GET /viagens/minhas` (`PaginaViagensDoCondutor`, API v06 §2.7). */
export interface PaginaViagensDoCondutor {
  total: number;
  pagina: number;
  tamanho: number;
  viagens: ViagemDoCondutor[];
}

/** Condutor como a API o mostra a outros utilizadores (`CondutorViagem`): só dados públicos. */
export interface CondutorPublico {
  id: string;
  nome: string;
  classificacaoMedia: number | null;
}

/**
 * Detalhe de `GET /viagens/{id}` (`DetalhesViagem`, RF-F003-06, RF-F008-10), com os lugares
 * oferecidos e os disponíveis. `estimativaIndisponivelMotivo` explica porque falta a estimativa
 * (por exemplo, rota por calcular).
 */
export interface DetalhesViagem {
  id: string;
  origem: string;
  destino: string;
  partidaEm: string;
  lugaresDisponiveis: number;
  lugaresOferecidos: number;
  estado: EstadoViagem;
  distanciaKm: number | null;
  duracaoMinutos: number | null;
  condutorId: string;
  condutor: CondutorPublico | null;
  pontosAdicionais: number;
  estimativaCusto: EstimativaCusto | null;
  estimativaIndisponivelMotivo: string | null;
  /**
   * Pedido pendente ou aceite de quem consulta nesta viagem (RF-F004-06), ou `null`: sem pedido,
   * pedido rejeitado ou cancelado, ou o próprio condutor. Com `estado` `Aceite` o utilizador vê os
   * passageiros e os avisos (P-13).
   */
  minhaParticipacao: ParticipacaoPropria | null;
}

/** Participação do próprio no detalhe (`ParticipacaoPropria`); `id` é o que se cancela. */
export interface ParticipacaoPropria {
  id: string;
  estado: 'Pendente' | 'Aceite';
}
