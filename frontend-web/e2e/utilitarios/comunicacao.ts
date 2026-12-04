/**
 * Mensagens, avisos e notificações criados ou lidos pela API (AUX-05), para preparar e confirmar os
 * cenários de F005, F006 e F009. Não passam pelo browser.
 */
import { pedirApiComSucesso } from './api';
import { Conta, criarContaComNomeUnico, idDe, tokenDe } from './contas';
import {
  criarViagem,
  decidirPedido,
  passageiroAceite,
  pedirParticipacao,
  sufixoUnico,
  Viagem,
} from './viagens';

/** Notificação lida pela API (`GET /notificacoes`), com os campos que os testes usam. */
export interface NotificacaoApi {
  id: string;
  tipo: string;
  titulo: string;
  conteudo: string;
  viagemId: string | null;
  remetenteId: string | null;
  lidaEm: string | null;
}

/** Envia uma mensagem individual de `remetente` para `destinatario` (`POST /mensagens`). */
export async function enviarMensagem(remetente: Conta, destinatario: Conta, texto: string) {
  const corpo = { destinatarioId: idDe(destinatario), conteudo: texto };
  await pedirApiComSucesso('POST', '/mensagens', 201, corpo, tokenDe(remetente));
}

/** O condutor publica um aviso na viagem (`POST /viagens/{id}/avisos`). */
export async function publicarAviso(condutor: Conta, viagem: Viagem, texto: string) {
  const caminho = `/viagens/${viagem.id}/avisos`;
  await pedirApiComSucesso('POST', caminho, 201, { conteudo: texto }, tokenDe(condutor));
}

/** Avisos da viagem que `conta` pode ler (`GET /viagens/{id}/avisos`; falha se não puder). */
export async function avisosDaViagem(conta: Conta, viagem: Viagem) {
  const caminho = `/viagens/${viagem.id}/avisos`;
  return (await pedirApiComSucesso('GET', caminho, 200, undefined, tokenDe(conta))) as {
    conteudo: string;
  }[];
}

/** As notificações da conta, da mais recente para a mais antiga (primeira página, até 50). */
export async function notificacoesDe(conta: Conta): Promise<NotificacaoApi[]> {
  const caminho = '/notificacoes?pagina=1&tamanhoPagina=50';
  const pagina = (await pedirApiComSucesso('GET', caminho, 200, undefined, tokenDe(conta))) as {
    itens: NotificacaoApi[];
  };
  return pagina.itens;
}

/** Número de conversas da conta (`GET /mensagens/conversas`). */
export async function totalDeConversas(conta: Conta): Promise<number> {
  const caminho = '/mensagens/conversas?pagina=1&tamanho=20';
  const pagina = (await pedirApiComSucesso('GET', caminho, 200, undefined, tokenDe(conta))) as {
    total: number;
  };
  return pagina.total;
}

/** O que `prepararSeisNotificacoes` criou e os testes voltam a usar. */
export interface SeisNotificacoes {
  condutor: Conta;
  /** Viagem do condutor em que o passageiro está aceite e onde foi publicado o aviso. */
  viagemAceite: Viagem;
  aviso: string;
}

/**
 * Dá ao `passageiro` uma notificação de cada um dos seis tipos, por esta ordem: Pedido recebido
 * (numa viagem própria, com um pedido de outra conta), Pedido aceite, Pedido rejeitado, Alteração
 * da viagem (o condutor muda os lugares), Aviso do condutor e Nova mensagem. Precondição de
 * ST-WEB-F006-01 e ST-WEB-F009-04.
 */
export async function prepararSeisNotificacoes(passageiro: Conta): Promise<SeisNotificacoes> {
  const condutor = await criarContaComNomeUnico('CD');
  const outro = await criarContaComNomeUnico('PB');

  // 1. Pedido recebido: o passageiro também é condutor de uma viagem, onde PB pede.
  await pedirParticipacao(outro, await criarViagem(passageiro));
  // 2. Pedido aceite.
  const viagemAceite = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, viagemAceite);
  // 3. Pedido rejeitado, noutra viagem do condutor.
  const viagemRejeitada = await criarViagem(condutor);
  await decidirPedido(condutor, await pedirParticipacao(passageiro, viagemRejeitada), 'rejeitar');
  // 4. Alteração da viagem: o condutor muda só os lugares (não chama os mapas).
  const dados = {
    origem: viagemAceite.origem,
    destino: viagemAceite.destino,
    partidaEm: viagemAceite.partidaEm,
    lugares: 2,
  };
  await pedirApiComSucesso('PUT', `/viagens/${viagemAceite.id}`, 204, dados, tokenDe(condutor));
  // 5. Aviso do condutor.
  const aviso = `Aviso ${sufixoUnico()}: partida no parque norte.`;
  await publicarAviso(condutor, viagemAceite, aviso);
  // 6. Nova mensagem.
  await enviarMensagem(condutor, passageiro, `Mensagem ${sufixoUnico()}`);

  return { condutor, viagemAceite, aviso };
}
