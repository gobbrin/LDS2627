/** Tipos de notificação, com os nomes do enum `TipoNotificacao` do backend. */
export type TipoNotificacao =
  | 'PedidoRecebido'
  | 'PedidoAceite'
  | 'PedidoRejeitado'
  | 'AlteracaoViagem'
  | 'Aviso'
  | 'NovaMensagem';

/**
 * Notificação pessoal (`NotificacaoPessoal`). `remetenteId` é o autor da mensagem nas
 * notificações `NovaMensagem` e `null` nos outros tipos (API v06, DEF-BE-053).
 */
export interface NotificacaoPessoal {
  id: string;
  utilizadorId: string;
  viagemId: string | null;
  remetenteId: string | null;
  tipo: TipoNotificacao;
  titulo: string;
  conteudo: string;
  lidaEm: string | null;
  criadaEm: string;
}

/** Resposta de `PUT /notificacoes/ler-todas` (`NotificacoesMarcadas`): quantas foram marcadas. */
export interface NotificacoesMarcadas {
  marcadas: number;
}

/** Página de `GET /notificacoes` (`PaginaNotificacoes`). */
export interface PaginaNotificacoes {
  itens: NotificacaoPessoal[];
  pagina: number;
  tamanhoPagina: number;
  total: number;
  totalPaginas: number;
  naoLidas: number;
}
