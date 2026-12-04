import { InjectionToken } from '@angular/core';

export interface Configuracao {
  apiBaseUrl: string;
}
export const CONFIGURACAO = new InjectionToken<Configuracao>('CONFIGURACAO');

/**
 * Valida o conteúdo de `config.json` (I069). Recebe: o JSON lido. Devolve: a configuração com
 * o endereço normalizado (sem `/` final). Lança um erro com a mensagem a mostrar se o endereço
 * faltar ou não for aceitável.
 */
export function validarConfiguracao(valor: unknown): Configuracao {
  const url = new URL(lerEnderecoApi(valor));
  if (!enderecoApiAceitavel(url)) {
    throw new Error('Usa um endereço HTTPS terminado em /api/v1 (HTTP apenas em localhost).');
  }
  return { apiBaseUrl: url.href.replace(/\/$/, '') };
}

/** Devolve o texto de `apiBaseUrl`, ou lança um erro se o objeto não o tiver. */
function lerEnderecoApi(valor: unknown): string {
  const endereco = (valor as { apiBaseUrl?: unknown } | null)?.apiBaseUrl;
  if (typeof endereco !== 'string') {
    throw new Error('A configuração não contém o endereço da API.');
  }
  return endereco;
}

/**
 * Regras do endereço da API: HTTPS (HTTP só no próprio computador), sem credenciais, sem
 * parâmetros nem fragmento, e o caminho `/api/v1`.
 */
function enderecoApiAceitavel(url: URL): boolean {
  const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
  const protocoloAceite = url.protocol === 'https:' || (local && url.protocol === 'http:');
  const semExtras = !url.username && !url.password && !url.search && !url.hash;
  return protocoloAceite && semExtras && /^\/api\/v1\/?$/.test(url.pathname);
}

// Indica se o URL coincide com a base configurada da API ou aponta para um caminho dentro dessa base.
export function pertenceApi(url: string, config: Configuracao): boolean {
  return url.startsWith(config.apiBaseUrl + '/') || url === config.apiBaseUrl;
}

// Carrega e valida a configuração publicada junto da aplicação, sem reutilizar uma versão em cache.
export async function carregarConfiguracao(): Promise<Configuracao> {
  const resposta = await fetch(new URL('config.json', document.baseURI), { cache: 'no-store' });
  if (!resposta.ok) throw new Error('Não foi possível carregar a configuração.');
  return validarConfiguracao(await resposta.json());
}
