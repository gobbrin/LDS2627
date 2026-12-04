import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { NotificacaoUiService } from '../../core/notificacao-ui.service';
import { SessaoService } from '../../core/sessao.service';
import { AvisoDaViagem } from '../../shared/models/comunicacao';
import { DetalhesViagem } from '../../shared/models/viagem';
import { RESPOSTAS_API } from '../../../testing/respostas-api';
import { descricaoDoFoco, simularMolduraDaAplicacao } from '../../../testing/acessibilidade';

/** Avisos da viagem (I074, F005: RF-F005-05 a RF-F005-07; AT-WEB-F005-06 a 08). */
describe('Avisos da viagem', () => {
  const base = 'http://localhost:5100/api/v1';
  const eu = '22222222-2222-4222-8222-222222222222';
  const id = '11111111-1111-4111-8111-111111111111';
  const urlDetalhe = `${base}/viagens/${id}`;
  const urlAvisos = `${base}/viagens/${id}/avisos`;
  let http: HttpTestingController;
  // V6-02, V6-04: a moldura da aplicação (com o seu <main id="conteudo">) está sempre presente.
  let moldura: HTMLElement;

  const detalhe = (condutorId: string): DetalhesViagem => ({
    id,
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: '2026-12-01T08:00:00Z',
    lugaresDisponiveis: 2,
    lugaresOferecidos: 3,
    estado: 'Ativa',
    distanciaKm: 52.4,
    duracaoMinutos: 75,
    condutorId,
    condutor: null,
    pontosAdicionais: 0,
    estimativaCusto: null,
    estimativaIndisponivelMotivo: null,
    minhaParticipacao: null,
  });
  const aviso = (n: number): AvisoDaViagem => ({
    id: `a-${n}`,
    viagemId: id,
    condutorId: eu,
    conteudo: `Aviso ${n}`,
    criadoEm: '2026-11-20T10:00:00Z',
  });

  beforeEach(() => {
    sessionStorage.clear();
    moldura = simularMolduraDaAplicacao();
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
      accessToken: `a.${btoa(JSON.stringify({ sub: eu, exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
  });

  afterEach(() => {
    http.verify();
    TestBed.inject(SessaoService).terminar();
    moldura.remove();
  });

  /** Abre `/avisos/:id` e responde ao detalhe (quem é o condutor) e à lista. */
  async function abrir(condutorId: string, avisos: AvisoDaViagem[] = []) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/avisos/${id}`);
    harness.detectChanges();
    http.expectOne(urlDetalhe).flush(detalhe(condutorId));
    http.expectOne(urlAvisos).flush(avisos);
    harness.detectChanges();
    return { harness, raiz: harness.routeNativeElement as HTMLElement };
  }

  function escrever(harness: RouterTestingHarness, raiz: HTMLElement, texto: string) {
    const campo = raiz.querySelector('textarea')!;
    campo.value = texto;
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
  }

  const botao = (raiz: HTMLElement, texto: string) =>
    [...raiz.querySelectorAll('button')].find((b) => b.textContent?.includes(texto))!;

  it('o condutor publica com o corpo { conteudo } e a lista é pedida de novo', async () => {
    const { harness, raiz } = await abrir(eu);
    escrever(harness, raiz, '  Saio 10 minutos mais tarde.  ');
    expect(raiz.textContent).toContain('/100');
    botao(raiz, 'Publicar aviso').click();
    const pedido = http.expectOne((r) => r.url === urlAvisos && r.method === 'POST');
    expect(pedido.request.body).toEqual({ conteudo: 'Saio 10 minutos mais tarde.' });
    pedido.flush(
      { id: 'a-1', conteudo: 'Saio 10 minutos mais tarde.', criadoEm: '2026-11-20T10:00:00Z' },
      {
        status: 201,
        statusText: 'Created',
      },
    );
    http.expectOne((r) => r.url === urlAvisos && r.method === 'GET').flush([aviso(1)]);
    harness.detectChanges();
    // O ngModel escreve no campo de forma assíncrona.
    await harness.fixture.whenStable();
    expect(raiz.textContent).toContain('Aviso 1');
    expect(raiz.querySelector('textarea')!.value).toBe('');
    // RC25-08 (UC-F005-04 passo 7): o envio é confirmado numa região de estado.
    expect(raiz.querySelector('[role=status]')?.textContent).toContain(
      'Aviso enviado aos passageiros aceites.',
    );
  });

  it('o passageiro aceite lê a lista e não vê o formulário', async () => {
    const { raiz } = await abrir('outro-condutor', [aviso(2), aviso(1)]);
    expect(raiz.querySelector('form')).toBeNull();
    // A explicação da viagem não ativa é só para o condutor.
    expect(raiz.textContent).not.toContain('Só se publicam avisos');
    const textos = [...raiz.querySelectorAll('article')].map((a) => a.textContent);
    expect(textos[0]).toContain('Aviso 2');
    expect(textos[1]).toContain('Aviso 1');
  });

  it('quem não participa vê o 403 da API na página, sem aviso global', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/avisos/${id}`);
    harness.detectChanges();
    http.expectOne(urlDetalhe).flush(detalhe('outro-condutor'));
    http
      .expectOne(urlAvisos)
      .flush(RESPOSTAS_API.semPermissaoAvisos, { status: 403, statusText: 'Forbidden' });
    harness.detectChanges();
    const raiz = harness.routeNativeElement as HTMLElement;
    expect(raiz.querySelector('[role=alert]')?.textContent).toContain(
      RESPOSTAS_API.semPermissaoAvisos.erro,
    );
    expect(TestBed.inject(NotificacaoUiService).mensagem()).toBeNull();
    // RC25-15: com o erro não aparece também «Sem avisos disponíveis.».
    expect(raiz.textContent).not.toContain('Sem avisos disponíveis.');
  });

  it('enquanto a lista não chega mostra «A carregar os avisos…» e não o estado vazio (RC25-15)', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/avisos/${id}`);
    harness.detectChanges();
    const raiz = harness.routeNativeElement as HTMLElement;
    expect(raiz.textContent).toContain('A carregar os avisos…');
    expect(raiz.textContent).not.toContain('Sem avisos disponíveis.');
    http.expectOne(urlDetalhe).flush(detalhe('outro-condutor'));
    http.expectOne(urlAvisos).flush([]);
    harness.detectChanges();
    expect(raiz.textContent).toContain('Sem avisos disponíveis.');
  });

  it('aviso vazio não chama a API, diz o que falta junto do campo e foca-o (RC28-10)', async () => {
    const { harness, raiz } = await abrir(eu);
    escrever(harness, raiz, '   ');
    expect(botao(raiz, 'Publicar aviso').disabled).toBeFalse();
    botao(raiz, 'Publicar aviso').click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(document.activeElement).toBe(raiz.querySelector('textarea'));
    expect(descricaoDoFoco()).toContain('Escreve o aviso.');
  });

  it('viagem que já não está ativa: o 409 aparece tal como vem (AT-WEB-F005-08)', async () => {
    const { harness, raiz } = await abrir(eu);
    escrever(harness, raiz, 'Atraso');
    botao(raiz, 'Publicar aviso').click();
    http
      .expectOne((r) => r.url === urlAvisos && r.method === 'POST')
      .flush({ erro: 'A viagem não está ativa.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(raiz.querySelector('[role=alert]')?.textContent).toContain('A viagem não está ativa.');
  });

  it('viagem concluída: o condutor lê os avisos sem formulário e sabe porquê (RC25-D2)', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/avisos/${id}`);
    harness.detectChanges();
    http.expectOne(urlDetalhe).flush({ ...detalhe(eu), estado: 'Concluida' });
    http.expectOne(urlAvisos).flush([aviso(1)]);
    harness.detectChanges();
    const raiz = harness.routeNativeElement as HTMLElement;
    expect(raiz.querySelector('form')).toBeNull();
    expect(raiz.textContent).toContain('Só se publicam avisos em viagens ativas.');
    expect(raiz.textContent).toContain('Aviso 1');
  });

  it('um identificador mal formado não chama a API', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/avisos/a.b');
    harness.detectChanges();
    const raiz = harness.routeNativeElement as HTMLElement;
    expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Viagem não encontrada.');
    botao(raiz, 'Atualizar avisos').click();
  });
});
