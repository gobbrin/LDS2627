import { HttpRequest, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { SessaoService } from '../../core/sessao.service';
import { NotificacaoPessoal, PaginaNotificacoes } from '../../shared/models/notificacao';
import { TempoRealService } from '../../core/tempo-real.service';

/** Alinhamento das notificações (I075) ao contrato da I112: `remetenteId` e paginação. */
describe('Notificações alinhadas ao contrato da I112', () => {
  const base = 'http://localhost:5100/api/v1';
  const remetente = '44444444-4444-4444-8444-444444444444';
  let http: HttpTestingController;

  const lista = (r: HttpRequest<unknown>) => r.url === base + '/notificacoes';
  const notificacao = (alteracoes: Partial<NotificacaoPessoal>): NotificacaoPessoal => ({
    id: 'n-1',
    utilizadorId: 'aluno-1',
    viagemId: null,
    remetenteId: null,
    tipo: 'PedidoAceite',
    titulo: 'Pedido aceite',
    conteudo: 'O teu pedido foi aceite.',
    lidaEm: null,
    criadaEm: '2026-11-20T10:00:00Z',
    ...alteracoes,
  });
  const caixa = (itens: NotificacaoPessoal[]): PaginaNotificacoes => ({
    itens,
    pagina: 1,
    tamanhoPagina: 20,
    total: itens.length,
    totalPaginas: 1,
    naoLidas: itens.filter((n) => !n.lidaEm).length,
  });

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        { provide: CONFIGURACAO, useValue: { apiBaseUrl: base } },
        provideRouter(routes),
        provideHttpClient(withInterceptors([autenticacaoInterceptor, erroInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessaoService).iniciar({
      accessToken: `a.${btoa(JSON.stringify({ sub: 'aluno-1', exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
  });

  afterEach(() => {
    http.match(base + '/autenticacao/bilhete-hub');
    http.verify();
    TestBed.inject(SessaoService).terminar();
  });

  async function abrir() {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/notificacoes');
    harness.detectChanges();
    return { harness, raiz: harness.routeNativeElement as HTMLElement };
  }

  it('pede a página com pagina e tamanhoPagina', async () => {
    await abrir();
    const pedido = http.expectOne(lista);
    expect(pedido.request.params.get('pagina')).toBe('1');
    expect(pedido.request.params.get('tamanhoPagina')).toBe('20');
    pedido.flush(caixa([]));
  });

  it('uma mensagem nova liga à conversa com o remetente; as outras à viagem', async () => {
    const { harness, raiz } = await abrir();
    http.expectOne(lista).flush(
      caixa([
        notificacao({
          id: 'n-1',
          tipo: 'NovaMensagem',
          titulo: 'Nova mensagem',
          remetenteId: remetente,
        }),
        notificacao({ id: 'n-2', viagemId: 'v-1' }),
      ]),
    );
    harness.detectChanges();
    const ligacoes = [...raiz.querySelectorAll('a')].map((a) => a.getAttribute('href'));
    expect(ligacoes).toContain(`/mensagens?destinatario=${remetente}`);
    expect(ligacoes).toContain('/pesquisa/v-1');
  });

  it('marcar como lida faz PUT sem corpo e recarrega', async () => {
    const { harness, raiz } = await abrir();
    http.expectOne(lista).flush(caixa([notificacao({})]));
    harness.detectChanges();
    const botao = [...raiz.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('Marcar como lida'),
    )!;
    botao.click();
    const ler = http.expectOne(base + '/notificacoes/n-1/ler');
    expect(ler.request.method).toBe('PUT');
    expect(ler.request.body).toBeNull();
    ler.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne(lista).flush(caixa([{ ...notificacao({}), lidaEm: '2026-11-20T11:00:00Z' }]));
    harness.detectChanges();
    await harness.fixture.whenStable();
    // RC26-08: o botão sai do ecrã e o foco passa para o título da notificação.
    expect(document.activeElement?.id).toBe('notificacao-n-1');
  });

  const ligacao = (raiz: HTMLElement, texto: string) =>
    [...raiz.querySelectorAll('a')].find((a) => a.textContent?.includes(texto))!;

  it('abrir a ligação de uma notificação por ler marca-a como lida (RC26-01)', async () => {
    const { harness, raiz } = await abrir();
    http.expectOne(lista).flush(caixa([notificacao({ id: 'n-1', viagemId: 'v-1' })]));
    harness.detectChanges();
    ligacao(raiz, 'Consultar viagem').click();
    const ler = http.expectOne(base + '/notificacoes/n-1/ler');
    expect(ler.request.method).toBe('PUT');
    expect(ler.request.body).toBeNull();
    ler.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    // Os pedidos da página para onde a ligação navegou não interessam a este teste.
    http.match(() => true);
  });

  it('abrir a ligação de uma notificação já lida não volta a marcar', async () => {
    const { harness, raiz } = await abrir();
    http
      .expectOne(lista)
      .flush(caixa([notificacao({ id: 'n-1', viagemId: 'v-1', lidaEm: '2026-11-20T11:00:00Z' })]));
    harness.detectChanges();
    ligacao(raiz, 'Consultar viagem').click();
    http.expectNone(base + '/notificacoes/n-1/ler');
    await harness.fixture.whenStable();
    http.match(() => true);
  });

  const botao = (raiz: HTMLElement, texto: string) =>
    [...raiz.querySelectorAll('button')].find((b) => b.textContent?.includes(texto))!;

  it('marcar todas como lidas faz PUT sem corpo e recarrega', async () => {
    const { harness, raiz } = await abrir();
    http.expectOne(lista).flush(caixa([notificacao({})]));
    harness.detectChanges();
    botao(raiz, 'Marcar todas como lidas').click();
    const pedido = http.expectOne(base + '/notificacoes/ler-todas');
    expect(pedido.request.method).toBe('PUT');
    expect(pedido.request.body).toBeNull();
    pedido.flush({ marcadas: 1 });
    http.expectOne(lista).flush(caixa([]));
  });

  it('pedido recebido liga à gestão e aviso ao detalhe da viagem (RC25-D3)', async () => {
    const { harness, raiz } = await abrir();
    http
      .expectOne(lista)
      .flush(
        caixa([
          notificacao({ id: 'n-1', tipo: 'PedidoRecebido', viagemId: 'v-1' }),
          notificacao({ id: 'n-2', tipo: 'Aviso', viagemId: 'v-2' }),
        ]),
      );
    harness.detectChanges();
    const ligacoes = [...raiz.querySelectorAll('a')].map((a) => a.getAttribute('href'));
    expect(ligacoes).toContain('/participacoes/v-1');
    // Quem cancelou a participação já não lê os avisos: a ligação vai para o detalhe.
    expect(ligacoes).toContain('/pesquisa/v-2');
    expect(ligacoes).not.toContain('/avisos/v-2');
  });

  it('muda de página pelo total de páginas da API', async () => {
    const { harness, raiz } = await abrir();
    http.expectOne(lista).flush({ ...caixa([notificacao({})]), total: 25, totalPaginas: 2 });
    harness.detectChanges();
    expect(botao(raiz, 'Anterior').disabled).toBeTrue();
    botao(raiz, 'Seguinte').click();
    await harness.fixture.whenStable();
    const pedido = http.expectOne(lista);
    expect(pedido.request.params.get('pagina')).toBe('2');
    pedido.flush({ ...caixa([]), pagina: 2, total: 25, totalPaginas: 2 });
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(raiz.textContent).toContain('Página 2 de 2');
    // RC26-08: a página fica no URL e o foco vai para o título.
    expect(TestBed.inject(Router).url).toBe('/notificacoes?pagina=2');
    expect(document.activeElement?.id).toBe('titulo-notificacoes');
    expect(botao(raiz, 'Seguinte').disabled).toBeTrue();
  });

  it('um aviso do hub recarrega em fundo sem apagar o erro mostrado', async () => {
    const { harness, raiz } = await abrir();
    http
      .expectOne(lista)
      .flush({ erro: 'Ocorreu um erro inesperado.' }, { status: 500, statusText: 'Erro' });
    harness.detectChanges();
    const erro = raiz.querySelector('[role=alert]')?.textContent;
    TestBed.inject(TempoRealService).avisarAlteracaoLocal();
    http.expectOne(lista).flush(caixa([notificacao({})]));
    harness.detectChanges();
    expect(raiz.querySelector('[role=alert]')?.textContent).toBe(erro);
    expect(raiz.textContent).toContain('Pedido aceite');
  });

  it('abrir com ?pagina=2 pede a página 2 (RC26-08)', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/notificacoes?pagina=2');
    const pedido = http.expectOne(lista);
    expect(pedido.request.params.get('pagina')).toBe('2');
    pedido.flush({ ...caixa([]), pagina: 2, total: 25, totalPaginas: 2 });
  });
});
