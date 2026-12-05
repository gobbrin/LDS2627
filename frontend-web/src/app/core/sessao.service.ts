import { computed, DestroyRef, inject, Injectable, signal } from '@angular/core';
import { CONFIGURACAO } from './configuracao';
import { Sessao, TokenAcesso } from '../shared/models/sessao';

/**
 * Lê o `sub` (id do utilizador) e o `exp` do JWT, sem validar a assinatura (isso é da API).
 * Lança um erro se o token não tiver o formato esperado.
 */
function lerToken(token: string): { sub: string; exp: number } {
  const partes = token.split('.');
  if (partes.length !== 3) throw new Error('Token inválido.');
  // O conteúdo vem de fora: os campos ficam como desconhecidos até se verificar o tipo.
  const p = JSON.parse(atob(partes[1].replace(/-/g, '+').replace(/_/g, '/'))) as {
    sub?: unknown;
    exp?: unknown;
  };
  if (typeof p.sub !== 'string' || !p.sub || typeof p.exp !== 'number' || !Number.isFinite(p.exp))
    throw new Error('Token inválido.');
  return { sub: p.sub, exp: p.exp };
}

/**
 * Uma sessão guardada só vale se a validade for um número, não passar da do token, ainda não
 * tiver chegado e o utilizador for o do token (`sub`). Lança se o token estiver mal formado.
 */
function sessaoCoerente(sessao: Sessao): boolean {
  const token = lerToken(sessao.accessToken);
  return (
    Number.isFinite(sessao.expiraEm) &&
    sessao.expiraEm <= token.exp * 1000 &&
    sessao.utilizador?.id === token.sub &&
    sessao.expiraEm > Date.now()
  );
}

// Mantém a sessão da API configurada, recupera-a do armazenamento do browser e termina-a quando expira.
@Injectable({ providedIn: 'root' })
export class SessaoService {
  // A configuração faz parte da chave: mudar de backend não reutiliza a sessão anterior.
  private readonly chave = `campus-carpool:sessao:${inject(CONFIGURACAO).apiBaseUrl}`;
  private readonly estado = signal<Sessao | null>(null);
  private temporizador?: ReturnType<typeof setTimeout>;
  readonly utilizador = computed(() => this.estado()?.utilizador ?? null);
  readonly autenticado = computed(() => this.estado() !== null);

  /**
   * Verdadeiro se `id` é o do utilizador com sessão (por exemplo, para saber se quem vê é o
   * condutor). Compara sem distinguir maiúsculas, como os GUID. Sem sessão ou sem `id`, é falso.
   */
  eUtilizadorAtual(id: string | null | undefined): boolean {
    const atual = this.utilizador()?.id;
    return !!id && !!atual && id.toLowerCase() === atual.toLowerCase();
  }

  // Recupera a sessão guardada no arranque e cancela o temporizador quando o serviço é destruído.
  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.temporizador));
    this.recuperarSessaoGuardada();
  }

  /**
   * Ao arrancar, retoma a sessão guardada neste separador, se ainda for válida. Qualquer
   * problema (JSON estragado, token mal formado, sessão expirada) apaga-a.
   */
  private recuperarSessaoGuardada() {
    try {
      const guardada = sessionStorage.getItem(this.chave);
      if (!guardada) return;
      const sessao = JSON.parse(guardada) as Sessao;
      if (!sessaoCoerente(sessao)) throw new Error('Sessão inválida.');
      this.definir(sessao);
    } catch {
      this.terminar();
    }
  }

  iniciar(resposta: TokenAcesso): void {
    const token = lerToken(resposta.accessToken);
    if (!Number.isFinite(resposta.expiresIn) || resposta.expiresIn <= 0)
      throw new Error('Validade inválida.');
    const expiraEm = Math.min(Date.now() + resposta.expiresIn * 1000, token.exp * 1000);
    if (expiraEm <= Date.now()) throw new Error('Token expirado.');
    const sessao: Sessao = {
      accessToken: resposta.accessToken,
      expiraEm,
      utilizador: { id: token.sub },
    };
    // Se o browser bloquear o armazenamento, não anuncia uma sessão persistida.
    sessionStorage.setItem(this.chave, JSON.stringify(sessao));
    this.definir(sessao);
  }

  // Devolve o token da sessão válida. Se a sessão expirou, elimina-a e devolve null.
  obterToken(): string | null {
    if (this.expirou()) this.terminar();
    return this.estado()?.accessToken ?? null;
  }

  // A sessão está expirada se não existir ou se o instante de expiração (expiraEm, em ms) já tiver passado.
  expirou(): boolean {
    return !this.estado() || this.estado()!.expiraEm <= Date.now();
  }

  terminar(): void {
    clearTimeout(this.temporizador);
    this.estado.set(null);
    try {
      sessionStorage.removeItem(this.chave);
    } catch {
      /* O estado em memória é sempre limpo. */
    }
  }

  // Ativa a sessão recebida e agenda o fim. Se o prazo exceder o limite do temporizador do browser, volta a verificar mais tarde.
  private definir(sessao: Sessao): void {
    clearTimeout(this.temporizador);
    this.estado.set(sessao);
    this.temporizador = setTimeout(
      () => {
        if (this.expirou()) this.terminar();
        else this.definir(sessao);
      },
      Math.min(sessao.expiraEm - Date.now(), 2_147_483_647),
    );
  }
}
