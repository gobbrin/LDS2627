/** Resumo de uma conversa (`ResumoConversa`). */
export interface ResumoConversa {
  outroUtilizadorId: string;
  outroUtilizadorNome: string;
  ultimaMensagemId?: string;
  ultimaMensagem: string;
  ultimaMensagemEm?: string;
}

/** Página de `GET /mensagens/conversas` (`PaginaConversas`). */
export interface PaginaConversas {
  total: number;
  pagina: number;
  tamanho: number;
  conversas: ResumoConversa[];
}

/** Mensagem 1 para 1 (`MensagemIndividual`); sem `viagemId` desde a API v06. */
export interface MensagemIndividual {
  id: string;
  remetenteId: string;
  destinatarioId: string;
  conteudo: string;
  enviadoEm: string;
}

/** Aviso de `GET /viagens/{id}/avisos` (`AvisoDaViagem`). */
export interface AvisoDaViagem {
  id: string;
  viagemId: string;
  condutorId: string;
  conteudo: string;
  criadoEm: string;
}

/** Resposta de `POST /viagens/{id}/avisos` (201, `AvisoCriado`). */
export interface AvisoCriado {
  id: string;
  conteudo: string;
  criadoEm: string;
}
