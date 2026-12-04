import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import {
  HttpTransportType,
  HubConnection,
  HubConnectionBuilder,
  IHttpConnectionOptions,
} from '@microsoft/signalr';
import { CONFIGURACAO } from './configuracao';
import { autenticacaoInterceptor, erroInterceptor } from './interceptors';
import { SessaoService } from './sessao.service';
import {
  ESPERA_RELIGACAO_MS,
  ESTADO_SEM_LIGACAO,
  TempoRealService,
  enderecoHub,
} from './tempo-real.service';

/**
 * Alinhamento ao contrato da I112 (API v06 §3): o hub abre-se com um bilhete de uso único
 * pedido em POST /autenticacao/bilhete-hub; o JWT nunca vai no endereço.
 */
describe('Tempo real com bilhete do hub (contrato da I112)', () => {
  const base = 'http://localhost:5100/api/v1';
  const urlBilhete = base + '/autenticacao/bilhete-hub';
  let http: HttpTestingController;

  function token() {
    const corpo = { sub: 'aluno-1', exp: Math.floor(Date.now() / 1000) + 3600 };
    return `a.${btoa(JSON.stringify(corpo))}.c`;
  }

  /** Deixa correr as promessas pendentes (o serviço espera a resposta com firstValueFrom). */
  async function esperarPromessas() {
    for (let i = 0; i < 5; i++) await Promise.resolve();
  }

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        { provide: CONFIGURACAO, useValue: { apiBaseUrl: base } },
        provideRouter([]),
        provideHttpClient(withInterceptors([autenticacaoInterceptor, erroInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    jasmine.clock().install();
  });

  afterEach(() => {
    jasmine.clock().uninstall();
    http.verify();
    TestBed.resetTestingModule();
    sessionStorage.clear();
  });

  it('o endereço do hub fica na raiz do servidor e leva só o bilhete', () => {
    const url = enderecoHub(base, 'abc/+=');
    expect(url).toBe('http://localhost:5100/hubs/pedidos?bilhete=abc%2F%2B%3D');
    expect(url).not.toContain('access_token');
  });

  it('sem sessão não pede bilhete', () => {
    const servico = TestBed.inject(TempoRealService);
    TestBed.tick();
    http.expectNone(urlBilhete);
    expect(servico.estado()).toBe('Sem sessão');
  });

  it('com sessão pede o bilhete com o JWT no cabeçalho; se falhar, tenta de novo com outro', async () => {
    const jwt = token();
    TestBed.inject(SessaoService).iniciar({ accessToken: jwt, expiresIn: 3600 });
    const servico = TestBed.inject(TempoRealService);
    TestBed.tick();

    const pedido = http.expectOne(urlBilhete);
    expect(pedido.request.method).toBe('POST');
    expect(pedido.request.headers.get('Authorization')).toBe(`Bearer ${jwt}`);
    pedido.flush(
      { erro: 'O tempo real está ocupado de momento. Tenta novamente daqui a pouco.' },
      { status: 503, statusText: 'Service Unavailable' },
    );
    await esperarPromessas();
    expect(servico.estado()).toContain('Sem ligação imediata');

    jasmine.clock().tick(ESPERA_RELIGACAO_MS);
    // RC26-09: na tentativa automática o texto não volta a «A ligar…» (não se repete o anúncio).
    expect(servico.estado()).toBe(ESTADO_SEM_LIGACAO);
    http.expectOne(urlBilhete).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await esperarPromessas();
    expect(servico.estado()).toBe(ESTADO_SEM_LIGACAO);
  });

  describe('ligação ao hub', () => {
    /** Ligação falsa: guarda os handlers registados e deixa controlar o `start`. */
    function ligacaoFalsa(start: Promise<void> = Promise.resolve()) {
      const handlers: Record<string, () => void> = {};
      let aoFechar: () => void = () => undefined;
      const ligacao = {
        on: jasmine.createSpy('on').and.callFake((evento: string, f: () => void) => {
          handlers[evento] = f;
        }),
        onclose: jasmine.createSpy('onclose').and.callFake((f: () => void) => (aoFechar = f)),
        start: jasmine.createSpy('start').and.returnValue(start),
        stop: jasmine.createSpy('stop').and.returnValue(Promise.resolve()),
      };
      return { ligacao, handlers, fechar: () => aoFechar() };
    }

    /** Inicia a sessão, responde ao bilhete e devolve a ligação falsa e as opções usadas. */
    async function ligar(falsa = ligacaoFalsa()) {
      const withUrl = spyOn(HubConnectionBuilder.prototype, 'withUrl').and.callThrough();
      spyOn(HubConnectionBuilder.prototype, 'build').and.returnValue(
        falsa.ligacao as unknown as HubConnection,
      );
      TestBed.inject(SessaoService).iniciar({ accessToken: token(), expiresIn: 3600 });
      const servico = TestBed.inject(TempoRealService);
      TestBed.tick();
      http.expectOne(urlBilhete).flush({ bilhete: 'b-1', expiraEm: '2026-11-20T10:00:30Z' });
      await esperarPromessas();
      return { servico, withUrl, ...falsa };
    }

    it('liga só por WebSocket, sem negociação, com o bilhete no endereço', async () => {
      const { servico, withUrl } = await ligar();
      const [url, opcoes] = withUrl.calls.mostRecent().args as [string, IHttpConnectionOptions];
      expect(url).toBe('http://localhost:5100/hubs/pedidos?bilhete=b-1');
      expect(opcoes.skipNegotiation).toBeTrue();
      expect(opcoes.transport).toBe(HttpTransportType.WebSockets);
      expect(opcoes.accessTokenFactory).toBeUndefined();
      expect(servico.estado()).toBe('Ligado');
    });

    it('os três eventos do hub avisam as páginas', async () => {
      const { servico, handlers } = await ligar();
      const avisos = jasmine.createSpy('avisos');
      servico.alteracoes.subscribe(avisos);
      for (const evento of ['PedidoRecebido', 'PedidoAceite', 'PedidoRejeitado'])
        handlers[evento]();
      expect(avisos).toHaveBeenCalledTimes(3);
    });

    it('quando a ligação fecha, volta a ligar 15 s depois com um bilhete novo', async () => {
      const { fechar } = await ligar();
      fechar();
      http.expectNone(urlBilhete);
      jasmine.clock().tick(ESPERA_RELIGACAO_MS);
      http.expectOne(urlBilhete).flush(null, { status: 503, statusText: 'Service Unavailable' });
      await esperarPromessas();
    });

    it('se a sessão terminar durante o start, fecha a ligação e não religa', async () => {
      let terminarStart: () => void = () => undefined;
      const falsa = ligacaoFalsa(new Promise<void>((resolve) => (terminarStart = resolve)));
      const { servico } = await ligar(falsa);
      TestBed.inject(SessaoService).terminar();
      TestBed.tick();
      terminarStart();
      await esperarPromessas();
      expect(falsa.ligacao.stop).toHaveBeenCalled();
      jasmine.clock().tick(ESPERA_RELIGACAO_MS * 2);
      http.expectNone(urlBilhete);
      expect(servico.estado()).toBe('Sem sessão');
    });
  });

  it('no fim da sessão deixa de tentar ligar', async () => {
    const sessao = TestBed.inject(SessaoService);
    sessao.iniciar({ accessToken: token(), expiresIn: 3600 });
    const servico = TestBed.inject(TempoRealService);
    TestBed.tick();
    http.expectOne(urlBilhete).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await esperarPromessas();

    sessao.terminar();
    TestBed.tick();
    jasmine.clock().tick(ESPERA_RELIGACAO_MS * 2);
    http.expectNone(urlBilhete);
    expect(servico.estado()).toBe('Sem sessão');
  });
});
