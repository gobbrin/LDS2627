/**
 * Pedidos à API pública, feitos pelo próprio teste para preparar o estado (AUX-01, AUX-05) ou para
 * confirmar o resultado (por exemplo, um início de sessão recusado). Não passam pelo browser.
 */

/** Endereço da API, o mesmo do `public/config.json`. */
export const API = 'http://localhost:5100/api/v1';

/** Resposta de um pedido: código HTTP e corpo em JSON (`null` se vier vazio). */
export interface RespostaApi {
  estado: number;
  corpo: unknown;
}

/**
 * Faz um pedido à API. Recebe o método, o caminho (sem `/api/v1`), o corpo (opcional) e o token de
 * sessão (opcional). Devolve o código e o corpo; não lança exceção em respostas de erro.
 */
export async function pedirApi(
  metodo: string,
  caminho: string,
  corpo?: unknown,
  token?: string,
): Promise<RespostaApi> {
  const cabecalhos: Record<string, string> = {};
  if (corpo !== undefined) cabecalhos['Content-Type'] = 'application/json';
  if (token) cabecalhos['Authorization'] = `Bearer ${token}`;

  const resposta = await fetch(API + caminho, {
    method: metodo,
    headers: cabecalhos,
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
  });
  const texto = await resposta.text();
  return { estado: resposta.status, corpo: texto ? (JSON.parse(texto) as unknown) : null };
}

/**
 * Como `pedirApi`, mas falha o teste se a resposta não tiver o código esperado. Usado na preparação,
 * onde um erro da API quer dizer que o estado pedido pelo cenário não ficou criado.
 */
export async function pedirApiComSucesso(
  metodo: string,
  caminho: string,
  esperado: number,
  corpo?: unknown,
  token?: string,
): Promise<unknown> {
  const resposta = await pedirApi(metodo, caminho, corpo, token);
  if (resposta.estado !== esperado) {
    throw new Error(
      `Preparação falhou: ${metodo} ${caminho} deu ${resposta.estado} (esperado ${esperado}): ` +
        JSON.stringify(resposta.corpo),
    );
  }
  return resposta.corpo;
}
