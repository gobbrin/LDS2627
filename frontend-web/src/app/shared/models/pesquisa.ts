import { CondutorPublico } from './viagem';

/**
 * Filtros da pesquisa (RF-F003-01). Todos opcionais; `data` (AAAA-MM-DD) e `hora` (HH:mm) são
 * na hora de Portugal, que é como a API os interpreta.
 */
export interface FiltroPesquisa {
  origem: string;
  destino: string;
  data: string;
  hora: string;
}

/** Viagem de `GET /pesquisa/viagens` (`ViagemEncontrada` no backend). */
export interface ViagemEncontrada {
  id: string;
  origem: string;
  destino: string;
  partidaEm: string;
  lugaresDisponiveis: number;
  distanciaKm: number | null;
  duracaoMinutos: number | null;
  pontosAdicionais: number;
  condutor: CondutorPublico | null;
}

/** Resposta paginada de `GET /pesquisa/viagens`. */
export interface ResultadoPesquisa {
  total: number;
  pagina: number;
  tamanho: number;
  viagens: ViagemEncontrada[];
}
