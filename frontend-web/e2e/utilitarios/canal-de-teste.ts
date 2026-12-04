/**
 * Operações auxiliares da especificação (§4.4) que a API pública não tem. Vão ao canal de teste do
 * anfitrião (porta 5199), que só existe nesta suite.
 */

const CANAL = 'http://localhost:5199';

/** Faz um POST ao canal de teste e falha se a operação não for aceite. */
async function operar(caminho: string): Promise<void> {
  const resposta = await fetch(CANAL + caminho, { method: 'POST' });
  if (resposta.status !== 204) {
    throw new Error(`Operação auxiliar ${caminho} falhou com ${resposta.status}.`);
  }
}

/** AUX-02: tokens de confirmação enviados para o email, do mais antigo para o mais recente. */
export async function tokensDeConfirmacao(email: string): Promise<string[]> {
  const resposta = await fetch(`${CANAL}/tokens?email=${encodeURIComponent(email)}`);
  const corpo = (await resposta.json()) as { tokens: string[] };
  return corpo.tokens;
}

/**
 * AUX-02: número de emails de confirmação enviados para o email. Os testes comparam só este número, para
 * que uma falha nunca escreva os tokens no log nem no relatório publicado (T4a-03).
 */
export async function numeroDeTokens(email: string): Promise<number> {
  return (await tokensDeConfirmacao(email)).length;
}

/** AUX-02: o token de confirmação mais recente enviado para o email (falha se não houver nenhum). */
export async function ultimoToken(email: string): Promise<string> {
  const tokens = await tokensDeConfirmacao(email);
  if (tokens.length === 0) throw new Error(`Nenhum email de confirmação enviado para ${email}.`);
  return tokens[tokens.length - 1];
}

/**
 * Identificador de uma conta pelo email, mesmo por confirmar (ST-WEB-F005-03, caso A: a conta `NC`
 * não inicia sessão nem tem perfil público, por isso o teste não o sabe de outra forma).
 */
export async function idDaConta(email: string): Promise<string> {
  const resposta = await fetch(`${CANAL}/contas/id?email=${encodeURIComponent(email)}`);
  if (resposta.status !== 200)
    throw new Error(`Conta ${email} não encontrada (${resposta.status}).`);
  const corpo = (await resposta.json()) as { id: string };
  return corpo.id;
}

/** AUX-03: a ligação de confirmação da conta expira (recua 25 horas). */
export function expirarLigacao(email: string): Promise<void> {
  return operar(`/ligacoes/expirar?email=${encodeURIComponent(email)}`);
}

/** AUX-04: a API volta a aceitar um reenvio para a conta (recua a última ligação 2 minutos). */
export function passarLimiteDeReenvio(email: string): Promise<void> {
  return operar(`/ligacoes/recuar-reenvio?email=${encodeURIComponent(email)}`);
}

/** AUX-06: a partida da viagem passa para uma hora antes de agora. */
export function recuarPartida(viagemId: string): Promise<void> {
  return operar(`/viagens/${viagemId}/recuar-partida`);
}

/**
 * AUX-08: liga ou desliga a falha simulada do serviço de mapas nos pedidos feitos com a sessão da
 * conta indicada (pelo seu identificador). Só essa conta vê os mapas em baixo, por isso os outros
 * testes que correm ao mesmo tempo não são afetados.
 */
export function falharMapas(utilizadorId: string, ativa: boolean): Promise<void> {
  return operar(`/mapas/falha?utilizador=${utilizadorId}&ativa=${ativa}`);
}

/**
 * Executa `passos` com os mapas em falha para a conta (AUX-08) e repõe sempre os mapas no fim,
 * mesmo que um passo falhe.
 */
export async function comMapasEmFalha(utilizadorId: string, passos: () => Promise<void>) {
  await falharMapas(utilizadorId, true);
  try {
    await passos();
  } finally {
    await falharMapas(utilizadorId, false);
  }
}

/** AUX-09: liga ou desliga a falha simulada do envio de email para um destinatário. */
export function falharEmail(email: string, ativa: boolean): Promise<void> {
  return operar(`/email/falha?email=${encodeURIComponent(email)}&ativa=${ativa}`);
}
