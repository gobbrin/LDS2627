/**
 * Viagens de teste (especificação §4.3), criadas pela API (AUX-05) e pelo canal de teste (AUX-06,
 * AUX-07). As datas são relativas ao instante da execução; a origem e o destino levam um sufixo único
 * por viagem, para as pesquisas serem determinísticas.
 */
import { randomUUID } from 'node:crypto';
import { pedirApiComSucesso } from './api';
import { recuarPartida } from './canal-de-teste';
import { Conta, idDe, tokenDe } from './contas';

/** Viagem criada por um teste. */
export interface Viagem {
  id: string;
  origem: string;
  destino: string;
  /** Partida pedida na criação, em UTC (`…Z`). */
  partidaEm: string;
  lugares: number;
  sufixo: string;
}

/** Opções da criação: tudo tem um valor por omissão (V-FUT). */
export interface OpcoesViagem {
  lugares?: number;
  origem?: string;
  destino?: string;
  partidaEm?: string;
}

/** Pontos de um pedido de participação; um ponto a `null` segue a viagem (P-20). */
export interface Pontos {
  recolha: string | null;
  destino: string | null;
}

/** Ação do condutor ou do passageiro sobre um pedido. */
export type Decisao = 'aceitar' | 'rejeitar' | 'cancelar';

const UM_DIA_EM_MS = 24 * 60 * 60 * 1000;

/** Sufixo curto e único, para distinguir os locais de cada viagem. */
export function sufixoUnico(): string {
  return randomUUID().slice(0, 8);
}

/** Data daqui a `dias` dias, em UTC, sem segundos (como o formulário a enviaria). */
export function daquiADias(dias: number): string {
  const data = new Date(Date.now() + dias * UM_DIA_EM_MS);
  data.setUTCSeconds(0, 0);
  return data.toISOString();
}

/**
 * Viagem ativa de `condutor`. Por omissão é a `V-FUT`: «Porto <sufixo>» → «Braga <sufixo>», 3 lugares,
 * partida daqui a 2 dias. Com `lugares: 1` é a `V-UM`.
 */
export async function criarViagem(condutor: Conta, opcoes: OpcoesViagem = {}): Promise<Viagem> {
  const sufixo = sufixoUnico();
  const dados = {
    origem: opcoes.origem ?? `Porto ${sufixo}`,
    destino: opcoes.destino ?? `Braga ${sufixo}`,
    partidaEm: opcoes.partidaEm ?? daquiADias(2),
    lugares: opcoes.lugares ?? 3,
  };
  const criada = (await pedirApiComSucesso('POST', '/viagens', 201, dados, tokenDe(condutor))) as {
    id: string;
  };
  return { id: criada.id, ...dados, sufixo };
}

/**
 * Pedido de participação de `passageiro`; devolve o id da participação. Sem `pontos`, a recolha é
 * «Maia <sufixo da viagem>» e o destino segue o da viagem.
 */
export async function pedirParticipacao(
  passageiro: Conta,
  viagem: Viagem,
  pontos: Pontos = { recolha: `Maia ${viagem.sufixo}`, destino: null },
): Promise<string> {
  const corpo = { viagemId: viagem.id, ...pontos };
  const criado = (await pedirApiComSucesso(
    'POST',
    '/pedidos',
    201,
    corpo,
    tokenDe(passageiro),
  )) as {
    id: string;
  };
  return criado.id;
}

/** Aceita, rejeita (condutor) ou cancela (passageiro) um pedido pela API. */
export async function decidirPedido(
  conta: Conta,
  participacaoId: string,
  decisao: Decisao,
): Promise<void> {
  const caminho = `/participacoes/${participacaoId}/${decisao}`;
  await pedirApiComSucesso('POST', caminho, 204, undefined, tokenDe(conta));
}

/** O condutor aceita o pedido. */
export function aceitarPedido(condutor: Conta, participacaoId: string): Promise<void> {
  return decidirPedido(condutor, participacaoId, 'aceitar');
}

/** Pedido de `passageiro` (com os pontos indicados) já aceite pelo condutor. */
export async function passageiroAceite(
  condutor: Conta,
  passageiro: Conta,
  viagem: Viagem,
  pontos?: Pontos,
): Promise<string> {
  const participacaoId = await pedirParticipacao(passageiro, viagem, pontos);
  await aceitarPedido(condutor, participacaoId);
  return participacaoId;
}

/** `V-CHEIA`: um lugar, ocupado por `passageiro` com o pedido aceite (0 disponíveis). */
export async function criarViagemCheia(condutor: Conta, passageiro: Conta): Promise<Viagem> {
  const viagem = await criarViagem(condutor, { lugares: 1 });
  await passageiroAceite(condutor, passageiro, viagem);
  return viagem;
}

/** `V-PART`: viagem ativa cuja partida foi há uma hora (AUX-06). */
export async function criarViagemPartida(condutor: Conta): Promise<Viagem> {
  const viagem = await criarViagem(condutor);
  await recuarPartida(viagem.id);
  return viagem;
}

/** O condutor indisponibiliza a viagem pela API. */
export async function indisponibilizar(condutor: Conta, viagem: Viagem): Promise<void> {
  const caminho = `/viagens/${viagem.id}/indisponibilizar`;
  await pedirApiComSucesso('POST', caminho, 204, undefined, tokenDe(condutor));
}

/** `V-IND`: viagem indisponibilizada pelo condutor. */
export async function criarViagemIndisponivel(condutor: Conta): Promise<Viagem> {
  const viagem = await criarViagem(condutor);
  await indisponibilizar(condutor, viagem);
  return viagem;
}

/** `V-CONC`: viagem com `passageiro` aceite, partida recuada e concluída pelo condutor (AUX-07). */
export async function criarViagemConcluida(condutor: Conta, passageiro: Conta): Promise<Viagem> {
  const viagem = await criarViagem(condutor);
  await passageiroAceite(condutor, passageiro, viagem);
  await recuarPartida(viagem.id);
  const caminho = `/viagens/${viagem.id}/concluir`;
  await pedirApiComSucesso('POST', caminho, 204, undefined, tokenDe(condutor));
  return viagem;
}

/** `quem` avalia `avaliado` com `nota` (1 a 5) numa viagem concluída, pela API (`POST /avaliacoes`). */
export async function avaliar(quem: Conta, avaliado: Conta, viagem: Viagem, nota: number) {
  const corpo = { viagemId: viagem.id, avaliadoId: idDe(avaliado), classificacao: nota };
  await pedirApiComSucesso('POST', '/avaliacoes', 201, corpo, tokenDe(quem));
}

/**
 * Dá ao condutor uma classificação média conhecida: viagem concluída com `passageiro`, que o
 * avalia com `nota` (1 a 5).
 */
export async function avaliarCondutor(condutor: Conta, passageiro: Conta, nota: number) {
  const viagem = await criarViagemConcluida(condutor, passageiro);
  await avaliar(passageiro, condutor, viagem, nota);
}

/** Detalhes de uma viagem lidos pela API (`GET /viagens/{id}`). */
export interface DetalhesViagem {
  origem: string;
  destino: string;
  partidaEm: string;
  estado: string;
  lugaresDisponiveis: number;
  lugaresOferecidos: number;
  distanciaKm: number | null;
  duracaoMinutos: number | null;
  estimativaCusto: { custoPorParticipante: number } | null;
}

/** Lê os detalhes da viagem pela API, com a sessão de `conta`. */
export async function consultarViagem(conta: Conta, viagemId: string): Promise<DetalhesViagem> {
  const caminho = `/viagens/${viagemId}`;
  return (await pedirApiComSucesso(
    'GET',
    caminho,
    200,
    undefined,
    tokenDe(conta),
  )) as DetalhesViagem;
}

/** Pedidos pendentes da viagem lidos pela API (só o condutor os vê). */
export async function pedidosPendentes(condutor: Conta, viagemId: string) {
  const caminho = `/viagens/${viagemId}/pedidos`;
  return (await pedirApiComSucesso('GET', caminho, 200, undefined, tokenDe(condutor))) as {
    id: string;
    passageiroId: string;
  }[];
}

/** Pedidos feitos pela conta (`GET /historico`), para confirmar que nenhum foi criado. */
export async function pedidosDe(passageiro: Conta) {
  const caminho = '/historico?pagina=1&tamanho=50';
  const pagina = (await pedirApiComSucesso(
    'GET',
    caminho,
    200,
    undefined,
    tokenDe(passageiro),
  )) as {
    pedidosEfetuados: { id: string; viagemId: string; estado: string }[];
  };
  return pagina.pedidosEfetuados;
}
