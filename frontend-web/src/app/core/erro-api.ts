import { HttpContextToken, HttpErrorResponse } from '@angular/common/http';

/** Marca um pedido cujo erro é apresentado pela própria página, junto do formulário. */
export const ERRO_NA_PAGINA = new HttpContextToken<boolean>(() => false);

/** Erro de um pedido à API, já com o texto a mostrar ao utilizador. */
export class ErroApi extends Error {
  constructor(
    readonly status: number,
    mensagem: string,
  ) {
    super(mensagem);
  }
}

/** Texto do cliente para cada código, usado quando a API não traz mensagem própria. */
const ALTERNATIVAS: Record<number, string> = {
  0: 'Não foi possível contactar o servidor. Verifica a ligação e tenta novamente.',
  400: 'Confirma os dados introduzidos e tenta novamente.',
  401: 'A sessão não é válida. Inicia sessão novamente.',
  403: 'Não tens autorização para esta operação. Confirma se a conta está confirmada.',
  404: 'A informação pedida não está disponível.',
  409: 'Não foi possível concluir a operação. Atualiza a página e tenta novamente.',
  429: 'Foram feitos demasiados pedidos. Aguarda um momento e tenta novamente.',
  503: 'O serviço está temporariamente indisponível. Tenta novamente mais tarde.',
};

const ERRO_GENERICO = 'Ocorreu um erro no servidor. Tenta novamente mais tarde.';

/**
 * Converte a resposta de erro da API num ErroApi.
 * Recebe: a resposta HTTP de erro. Devolve: o código e o texto a mostrar.
 * A API responde sempre `{ erro: "texto" }` (contrato da I112), exceto o 401 por falta de
 * sessão, que vem sem corpo. Sem texto da API (rede, proxy com HTML, 401) usa-se a alternativa.
 */
export function normalizarErro(resposta: HttpErrorResponse): ErroApi {
  let mensagem = ALTERNATIVAS[resposta.status] ?? ERRO_GENERICO;
  // O texto da API mostra-se nos 4xx e nas falhas dos serviços externos (502, 503, 504).
  // Os outros 5xx ficam com o texto genérico, para nunca mostrarem detalhes internos.
  const mostraTextoDaApi =
    (resposta.status >= 400 && resposta.status < 500) || [502, 503, 504].includes(resposta.status);
  // O corpo do erro chega sem tipo (pode ser JSON, texto ou nada): o `erro` confirma-se a seguir.
  const corpo = resposta.error as { erro?: unknown } | null | undefined;
  const texto = corpo?.erro;
  if (mostraTextoDaApi && typeof texto === 'string' && texto.trim() !== '') {
    mensagem = texto.slice(0, 500);
  }
  return new ErroApi(resposta.status, mensagem);
}
