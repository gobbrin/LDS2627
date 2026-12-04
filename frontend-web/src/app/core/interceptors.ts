import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { CONFIGURACAO, pertenceApi } from './configuracao';
import { SessaoService } from './sessao.service';
import { NotificacaoUiService } from './notificacao-ui.service';
import { ERRO_NA_PAGINA, normalizarErro } from './erro-api';

/**
 * Junta `Authorization: Bearer <token>` aos pedidos para a API configurada (RNF-SEG-03).
 * Nunca envia o token a outros endereços nem às operações públicas de autenticação.
 */
export const autenticacaoInterceptor: HttpInterceptorFn = (pedido, seguinte) => {
  const config = inject(CONFIGURACAO);
  const sessao = inject(SessaoService);
  const publico = /\/autenticacao\/(login|registo|confirmar|reenviar-confirmacao)$/.test(
    pedido.url,
  );
  if (!pertenceApi(pedido.url, config) || publico) return seguinte(pedido);
  const token = sessao.obterToken();
  return seguinte(
    token ? pedido.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : pedido,
  );
};

/**
 * Trata os erros dos pedidos à API: converte-os em `ErroApi` (texto a mostrar). Um 401 de um
 * pedido da sessão atual termina a sessão e volta a `/entrar`; os outros erros aparecem no
 * aviso global, exceto se a página os mostrar ela própria (`erroNaPagina`).
 */
export const erroInterceptor: HttpInterceptorFn = (pedido, seguinte) => {
  const config = inject(CONFIGURACAO);
  const sessao = inject(SessaoService);
  const ui = inject(NotificacaoUiService);
  const router = inject(Router);
  return seguinte(pedido).pipe(
    catchError((resposta: unknown) => {
      if (!pertenceApi(pedido.url, config) || !(resposta instanceof HttpErrorResponse))
        return throwError(() => resposta);
      const erro = normalizarErro(resposta);
      const autorizacao = pedido.headers.get('Authorization');
      if (resposta.status === 401 && autorizacao) {
        // Uma resposta atrasada de uma sessão antiga não afeta uma sessão mais recente.
        if (autorizacao === `Bearer ${sessao.obterToken()}`) {
          sessao.terminar();
          ui.erro(erro.message, { manterAoNavegar: true });
          void router.navigate(['/entrar']);
        }
      } else if (!pedido.context.get(ERRO_NA_PAGINA)) {
        ui.erro(erro.message);
      }
      return throwError(() => erro);
    }),
  );
};
