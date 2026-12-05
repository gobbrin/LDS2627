import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import {
  HttpTransportType,
  HubConnection,
  HubConnectionBuilder,
  LogLevel,
} from '@microsoft/signalr';
import { Observable, Subject, firstValueFrom } from 'rxjs';
import { ApiClient } from './api-client';
import { CONFIGURACAO } from './configuracao';
import { SessaoService } from './sessao.service';
import { BilheteHub } from '../shared/models/sessao';

/** Eventos do hub que mudam pedidos ou participações (RF-F006-09, RF-F006-15). */
export const EVENTOS_DO_HUB = ['PedidoRecebido', 'PedidoAceite', 'PedidoRejeitado'];

/** Texto do estado quando a ligação falha; mantém-se nas tentativas automáticas seguintes. */
export const ESTADO_SEM_LIGACAO = 'Sem ligação imediata. Podes atualizar manualmente.';

/** Espera entre tentativas de ligação quando o hub falha ou fecha, em milissegundos. */
export const ESPERA_RELIGACAO_MS = 15000;

/**
 * Endereço do hub com o bilhete (contrato I112, API v06 §3).
 * Recebe o endereço base da API (`…/api/v1`) e o bilhete; devolve `…/hubs/pedidos?bilhete=…`.
 * O hub fica na raiz do servidor, fora de `/api/v1`. O JWT nunca vai no endereço.
 */
export function enderecoHub(apiBaseUrl: string, bilhete: string): string {
  const url = new URL('/hubs/pedidos', apiBaseUrl);
  url.searchParams.set('bilhete', bilhete);
  return url.href;
}

/** Estado de uma sessão de ligação: cancelada, ligação aberta e tentativa agendada. */
interface ControloLigacao {
  cancelado: boolean;
  ligacao: HubConnection | null;
  espera: ReturnType<typeof setTimeout> | undefined;
}

/**
 * Ligação em tempo real ao hub `/hubs/pedidos` (F006). Enquanto houver sessão:
 * 1. pede um bilhete em `POST /autenticacao/bilhete-hub`;
 * 2. liga-se com `?bilhete=`, só por WebSocket e sem negociação (o bilhete gasta-se no 1.º pedido);
 * 3. a cada evento do hub, emite em `alteracoes` para as páginas voltarem a pedir os dados.
 * Se a ligação falhar ou fechar, tenta de novo daqui a 15 s, sempre com um bilhete novo (a
 * religação automática do SignalR reutilizaria o bilhete gasto). No fim da sessão desliga e não
 * volta a ligar.
 */
@Injectable({ providedIn: 'root' })
export class TempoRealService {
  private readonly sessao = inject(SessaoService);
  private readonly api = inject(ApiClient);
  private readonly config = inject(CONFIGURACAO);

  /** Texto do estado da ligação, mostrado na página de notificações. */
  readonly estado = signal('Sem ligação');
  /** Fonte dos avisos; só este serviço escreve nela (pelo hub ou por `avisarAlteracaoLocal`). */
  private readonly avisos = new Subject<void>();
  /** Emite sempre que o hub avisa de uma alteração (ou que a ligação é restabelecida). */
  readonly alteracoes: Observable<void> = this.avisos.asObservable();

  constructor() {
    effect((onCleanup) => {
      if (!this.sessao.autenticado()) {
        this.estado.set('Sem sessão');
        return;
      }
      // Cada sessão tem o seu controlo: ao terminar a sessão, as tentativas pendentes param.
      const controlo: ControloLigacao = { cancelado: false, ligacao: null, espera: undefined };
      void this.ligar(controlo);
      onCleanup(() => this.desligar(controlo));
    });
  }

  /** Pede um bilhete, abre a ligação e regista os eventos. Em caso de falha, agenda nova tentativa. */
  private async ligar(controlo: ControloLigacao) {
    if (controlo.cancelado) return;
    // Nas tentativas automáticas depois de uma falha o texto não muda: a região de estado da
    // página de notificações anunciaria «A ligar…» e a falha a cada 15 s (RC26-09).
    // `untracked`: esta leitura corre dentro do `effect` da sessão e não o pode fazer depender
    // do estado (senão cada mudança do texto abriria outra ligação).
    if (untracked(this.estado) !== ESTADO_SEM_LIGACAO) this.estado.set('A ligar…');
    try {
      // erroNaPagina: a falha mostra-se no estado da ligação, não como aviso global.
      const resposta = await firstValueFrom(
        this.api.post<BilheteHub>('autenticacao/bilhete-hub', null, { erroNaPagina: true }),
      );
      if (controlo.cancelado) return;
      const ligacao = this.criarLigacao(resposta.bilhete);
      for (const evento of EVENTOS_DO_HUB) ligacao.on(evento, () => this.avisar(controlo));
      ligacao.onclose(() => this.agendar(controlo));
      controlo.ligacao = ligacao;
      await ligacao.start();
      if (controlo.cancelado) {
        await ligacao.stop();
        return;
      }
      this.estado.set('Ligado');
      // Pode ter havido alterações enquanto não havia ligação.
      this.avisar(controlo);
    } catch {
      if (controlo.cancelado) return;
      this.estado.set(ESTADO_SEM_LIGACAO);
      this.agendar(controlo);
    }
  }

  /** Cria a ligação SignalR com o bilhete: só WebSocket, sem negociação nem religação automática. */
  private criarLigacao(bilhete: string): HubConnection {
    return new HubConnectionBuilder()
      .withUrl(enderecoHub(this.config.apiBaseUrl, bilhete), {
        skipNegotiation: true,
        transport: HttpTransportType.WebSockets,
      })
      .configureLogging(LogLevel.None)
      .build();
  }

  /** Agenda uma nova tentativa de ligação, se a sessão ainda estiver aberta. */
  private agendar(controlo: ControloLigacao) {
    if (controlo.cancelado || !this.sessao.autenticado()) return;
    clearTimeout(controlo.espera);
    controlo.espera = setTimeout(() => void this.ligar(controlo), ESPERA_RELIGACAO_MS);
  }

  /**
   * Alteração feita nesta própria aplicação (por exemplo, marcar notificações como lidas): avisa
   * as páginas como o hub faria, para voltarem a pedir os dados e o menu atualizar o contador.
   */
  avisarAlteracaoLocal() {
    this.avisos.next();
  }

  /** Avisa as páginas de que os dados mudaram (evento do hub ou ligação restabelecida). */
  private avisar(controlo: ControloLigacao) {
    if (!controlo.cancelado) this.avisos.next();
  }

  /** Fim da sessão: cancela a tentativa agendada e fecha a ligação, sem religar. */
  private desligar(controlo: ControloLigacao) {
    controlo.cancelado = true;
    clearTimeout(controlo.espera);
    void controlo.ligacao?.stop();
  }
}
