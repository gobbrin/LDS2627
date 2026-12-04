/**
 * Respostas de erro reais da API v06 (contrato da I112), para os testes do web.
 *
 * Os textos são copiados do backend (controllers, serviços e `ContratoRespostasHttpTests`).
 * Os testes usam estas constantes em vez de escreverem corpos à mão: se a API mudar uma
 * mensagem, basta mudar aqui. O formato é sempre `{ erro: "texto" }`; só o 401 por falta de
 * sessão vem sem corpo.
 */
export const RESPOSTAS_API = {
  pedidoInvalido: { erro: 'Pedido inválido: campo em falta, a mais ou com tipo errado.' },
  credenciaisInvalidas: { erro: 'Credenciais inválidas.' },
  contaPorConfirmar: { erro: 'Conta por confirmar.' },
  emailInvalido: { erro: 'Email inválido.' },
  limitePedidos: { erro: 'Demasiados pedidos. Aguarda um minuto e tenta novamente.' },
  utilizadorNaoEncontrado: { erro: 'Utilizador não encontrado.' },
  viagemNaoEncontrada: { erro: 'Viagem não encontrada.' },
  viagemNaoAtiva: { erro: 'A viagem já não está ativa.' },
  viagemNaoAlteravel: { erro: 'A viagem já não pode ser alterada.' },
  mapasIndisponiveis: { erro: 'Serviço de mapas indisponível.' },
  mapasNaoConfigurados: { erro: 'Serviço de mapas não configurado.' },
  semLugares: { erro: 'Sem lugares disponíveis.' },
  pedidoJaExiste: { erro: 'Já existe um pedido ou participação ativa nesta viagem.' },
  // RC24-D2: o 409 diz a causa (aceite depois da partida).
  naoCancelavel: { erro: 'A participação aceite só pode ser cancelada até à hora de partida.' },
  avaliacaoJaExiste: {
    erro: 'Já existe uma avaliação deste utilizador. Pode alterar a avaliação existente.',
  },
  semPermissaoGerir: { erro: 'Não tens permissão para gerir esta viagem.' },
  semPermissaoPassageiros: { erro: 'Não tens permissão para ver os passageiros desta viagem.' },
  semPermissaoAvisos: { erro: 'Não tens permissão para aceder aos avisos desta viagem.' },
  semPermissaoCriarAviso: { erro: 'Não tens permissão para criar avisos nesta viagem.' },
  destinatarioInvalido: { erro: 'O destinatário não existe ou não tem a conta confirmada.' },
} as const;
