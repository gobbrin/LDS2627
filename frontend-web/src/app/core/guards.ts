import { inject } from '@angular/core';
import { CanActivateFn, CanDeactivateFn, Router } from '@angular/router';
import { SessaoService } from './sessao.service';

export function destinoInterno(valor: string | null): string {
  // Só caminhos internos: impede redirecionamentos externos e ciclos no login.
  const interno = valor !== null && /^\/(?![/\\])/.test(valor);
  return interno && !/^\/entrar([/?#]|$)/.test(valor) ? valor : '/inicio';
}
// Devolve autorização se houver uma sessão válida. Caso contrário, encaminha para a entrada com o destino interno de regresso (RF-F001-13).
export const autenticadoGuard: CanActivateFn = (_route, state) => {
  return inject(SessaoService).obterToken()
    ? true
    : inject(Router).createUrlTree(['/entrar'], {
        queryParams: { regresso: destinoInterno(state.url) },
      });
};
// Mantém os ecrãs de visitante acessíveis sem sessão e encaminha utilizadores autenticados para o início.
export const visitanteGuard: CanActivateFn = () => {
  return inject(SessaoService).obterToken() ? inject(Router).createUrlTree(['/inicio']) : true;
};

/** Página que pode ter alterações por guardar: diz se se pode sair dela (RC22-09). */
export interface ComAlteracoesPorGuardar {
  podeSair(): boolean;
}

/**
 * Antes de sair de uma página com formulário, pergunta-lhe se pode sair. A página pede
 * confirmação ao utilizador quando há alterações por guardar («Warn before navigation with
 * unsaved changes»). Devolve `true` para sair e `false` para ficar.
 */
export const alteracoesPorGuardarGuard: CanDeactivateFn<ComAlteracoesPorGuardar> = (pagina) =>
  pagina.podeSair();
