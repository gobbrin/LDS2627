/**
 * Indica se o passageiro ainda pode cancelar o seu pedido (RF-F004-15, RF-F004-16, P-03), pela
 * mesma regra do domínio: um pedido pendente cancela-se sempre; um pedido aceite só até à hora
 * de partida (depois, a participação fica como está, mesmo com a viagem concluída). Pedidos
 * rejeitados ou cancelados nunca se cancelam.
 * É a única regra de cancelar do web: usam-na o detalhe da viagem, o pedido na viagem e
 * «Os meus pedidos».
 * Recebe: o estado do pedido e a hora de partida da viagem (UTC, ISO 8601).
 * Devolve: verdadeiro se há botão (ou ligação) de cancelar a mostrar.
 */
export function podeCancelar(estado: string, partidaEm: string): boolean {
  if (estado === 'Pendente') return true;
  return estado === 'Aceite' && new Date(partidaEm).getTime() > Date.now();
}

/**
 * Motivo por que uma viagem não aceita pedidos de participação (RF-F004-01, RC24-11), pela mesma
 * ordem que a API verifica: estado, hora de partida e lugares.
 * Recebe: o estado, a hora de partida (UTC, ISO 8601) e os lugares disponíveis da viagem.
 * Devolve: a frase a mostrar, ou texto vazio se a viagem aceita pedidos.
 */
export function motivoSemPedidos(viagem: {
  estado: string;
  partidaEm: string;
  lugaresDisponiveis: number;
}): string {
  if (viagem.estado !== 'Ativa') return 'Esta viagem já não aceita pedidos: não está ativa.';
  if (new Date(viagem.partidaEm).getTime() <= Date.now())
    return 'Esta viagem já não aceita pedidos: já partiu.';
  if (viagem.lugaresDisponiveis <= 0) return 'Esta viagem não tem lugares disponíveis.';
  return '';
}
