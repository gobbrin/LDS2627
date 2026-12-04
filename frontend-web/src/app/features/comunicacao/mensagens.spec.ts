import { HttpRequest, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { SessaoService } from '../../core/sessao.service';
import { MensagemIndividual } from '../../shared/models/comunicacao';
import { RESPOSTAS_API } from '../../../testing/respostas-api';
import { descricaoDoFoco, simularMolduraDaAplicacao } from '../../../testing/acessibilidade';
import { formatarPartida } from '../../shared/datas';
import { INTERVALO_CONSULTA_MS, MAX_RESUMO_MENSAGEM } from './mensagens.page';
import { PRAZO_RESPOSTA_COMUNICACAO_MS } from './comunicacao-api.service';

/**
 * Alinhamento das mensagens (I074) ao contrato da I112: conversas paginadas, conversa por
 * cursor (`antesDe`, 50 de cada vez), mensagens 1 para 1 sem `viagemId`.
 */
describe('Mensagens alinhadas ao contrato da I112', () => {
  const base = 'http://localhost:5100/api/v1';
  const eu = 'aluno-1';
  const outro = '33333333-3333-4333-8333-333333333333';
  let http: HttpTestingController;
  // V6-02, V6-04: a moldura da aplicação (com o seu <main id="conteudo">) está sempre presente.
  let moldura: HTMLElement;

  const conversas = (r: HttpRequest<unknown>) => r.url === base + '/mensagens/conversas';
  const conversa = (r: HttpRequest<unknown>) => r.url === base + '/mensagens/conversa/' + outro;
  const mensagem = (n: number, remetenteId = outro): MensagemIndividual => ({
    id: `m-${n}`,
    remetenteId,
    destinatarioId: remetenteId === eu ? outro : eu,
    conteudo: `Mensagem ${n}`,
    enviadoEm: '2026-11-20T10:00:00Z',
  });
  // Segunda conversa, para os testes que mudam de conversa a meio de um pedido (RC25-02).
  const ana = '44444444-4444-4444-8444-444444444444';
  const conversaAna = (r: HttpRequest<unknown>) => r.url === base + '/mensagens/conversa/' + ana;
  const mensagemDaAna: MensagemIndividual = {
    id: 'a-1',
    remetenteId: ana,
    destinatarioId: eu,
    conteudo: 'Olá da Ana',
    enviadoEm: '2026-11-20T09:00:00Z',
  };
  /** Página de conversas com o Rui (última mensagem `ultimaDoRui`) e a Ana. */
  const paginaComDuas = (ultimaDoRui: string) => ({
    total: 2,
    pagina: 1,
    tamanho: 20,
    conversas: [
      {
        outroUtilizadorId: outro,
        outroUtilizadorNome: 'Rui',
        ultimaMensagemId: ultimaDoRui,
        ultimaMensagem: 'Olá',
        ultimaMensagemEm: '2026-11-20T10:00:00Z',
      },
      {
        outroUtilizadorId: ana,
        outroUtilizadorNome: 'Ana',
        ultimaMensagemId: 'a-1',
        ultimaMensagem: 'Olá da Ana',
        ultimaMensagemEm: '2026-11-20T09:00:00Z',
      },
    ],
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

  async function abrir(url: string) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    harness.detectChanges();
    return { harness, raiz: harness.routeNativeElement as HTMLElement };
  }

  function botao(raiz: HTMLElement, texto: string) {
    const encontrado = [...raiz.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(texto),
    );
    if (!encontrado) throw new Error(`Botão «${texto}» não encontrado`);
    return encontrado;
  }

  it('aceita resumos legados sem id e data da última mensagem', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    http.expectOne(conversas).flush([
      {
        outroUtilizadorId: outro,
        outroUtilizadorNome: 'Rui',
        ultimaMensagem: 'Olá da versão anterior',
      },
    ]);
    harness.detectChanges();
    const entrada = botao(raiz, 'Rui');
    expect(entrada.textContent).toContain('Olá da versão anterior');
    expect(entrada.textContent).toContain('Data indisponível');
  });

  it('recusa a conversa com a própria conta sem enviar pedidos de perfil ou mensagens', async () => {
    TestBed.inject(SessaoService).iniciar({
      accessToken: `a.${btoa(JSON.stringify({ sub: outro, exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    http.expectOne(conversas).flush({ pagina: 1, tamanho: 20, total: 0, conversas: [] });
    harness.detectChanges();
    expect(raiz.textContent).toContain('Não podes consultar uma conversa contigo próprio.');
    const campo = raiz.querySelector('textarea')!;
    campo.value = 'Olá';
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
    botao(raiz, 'Enviar mensagem').click();
    harness.detectChanges();
    expect(raiz.textContent).toContain('Não podes enviar mensagens para ti próprio.');
    http.expectNone(base + '/mensagens');
    http.expectNone(conversa);
    http.expectNone(base + '/utilizadores/' + outro);
  });

  it('pede as conversas paginadas e mostra o envelope { conversas }', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    const pedido = http.expectOne(conversas);
    expect(pedido.request.params.get('pagina')).toBe('1');
    expect(pedido.request.params.get('tamanho')).toBe('20');
    pedido.flush({
      total: 1,
      pagina: 1,
      tamanho: 20,
      conversas: [
        {
          outroUtilizadorId: outro,
          outroUtilizadorNome: 'Rui',
          ultimaMensagemId: 'm-1',
          ultimaMensagem: 'Olá',
          ultimaMensagemEm: '2026-11-20T10:00:00Z',
        },
      ],
    });
    harness.detectChanges();
    const entrada = botao(raiz, 'Rui').textContent ?? '';
    expect(entrada).toContain('Rui · ' + formatarPartida('2026-11-20T10:00:00Z'));
    expect(entrada).toContain('Olá');
  });

  it('normaliza o array legado e termina o estado de carregamento', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    http.expectOne(conversas).flush([
      {
        outroUtilizadorId: outro,
        outroUtilizadorNome: 'Rui',
        ultimaMensagemId: 'm-1',
        ultimaMensagem: 'Olá',
        ultimaMensagemEm: '2026-11-20T10:00:00Z',
      },
    ]);
    harness.detectChanges();
    expect(raiz.textContent).toContain('Rui');
    expect(raiz.textContent).not.toContain('A carregar as conversas…');
    expect(raiz.textContent).not.toContain('Sem conversas.');
  });

  it('termina o carregamento com erro recuperável se a API das conversas ficar pendente', async () => {
    jasmine.clock().install();
    try {
      const { harness, raiz } = await abrir('/mensagens');
      const pedido = http.expectOne(conversas);

      jasmine.clock().tick(PRAZO_RESPOSTA_COMUNICACAO_MS);
      harness.detectChanges();

      expect(pedido.cancelled).toBeTrue();
      expect(raiz.textContent).toContain(
        'O servidor demorou demasiado a responder. Verifica a ligação e tenta novamente.',
      );
      expect(raiz.textContent).not.toContain('A carregar as conversas…');
    } finally {
      jasmine.clock().uninstall();
    }
  });

  it('a lista mostra a data da última mensagem e corta o texto longo (RC25-D1, RC25-03)', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    const longa = 'a'.repeat(1000);
    http.expectOne(conversas).flush({
      total: 1,
      pagina: 1,
      tamanho: 20,
      conversas: [
        {
          outroUtilizadorId: outro,
          outroUtilizadorNome: 'Rui',
          ultimaMensagemId: 'm-1',
          ultimaMensagem: longa,
          ultimaMensagemEm: '2026-11-21T15:30:00Z',
        },
      ],
    });
    harness.detectChanges();
    const entrada = botao(raiz, 'Rui');
    expect(entrada.textContent).toContain(formatarPartida('2026-11-21T15:30:00Z'));
    expect(entrada.textContent).toContain('a'.repeat(MAX_RESUMO_MENSAGEM) + '…');
    expect(entrada.textContent).not.toContain('a'.repeat(MAX_RESUMO_MENSAGEM + 1));
    // A entrada quebra palavras longas (classe `conversa` em styles.css, que os testes carregam).
    expect(getComputedStyle(entrada).overflowWrap).toBe('anywhere');
  });

  it('uma mensagem sem espaços quebra dentro do cartão, sem deslocação horizontal (RC25-03)', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    http.expectOne(conversa).flush([{ ...mensagem(1), conteudo: 'a'.repeat(300) }]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();
    const texto = raiz.querySelector<HTMLElement>('article p.texto-livre')!;
    expect(getComputedStyle(texto).overflowWrap).toBe('anywhere');
    // Sem a quebra, os 300 «a» seguidos passavam muito além da largura do cartão.
    expect(texto.scrollWidth).toBeLessThanOrEqual(texto.clientWidth);
  });

  it('as anteriores de uma conversa que chegam depois de abrir outra são ignoradas (RC25-02)', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    const cinquenta = Array.from({ length: 50 }, (_, i) => mensagem(i + 51));
    http.expectOne(conversa).flush(cinquenta);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush(paginaComDuas('m-100'));
    harness.detectChanges();

    // Pede as anteriores do Rui e, antes da resposta, abre a conversa com a Ana.
    botao(raiz, 'Mensagens anteriores').click();
    const anterioresDoRui = http.expectOne(conversa);
    botao(raiz, 'Ana').click();
    http.expectOne(conversaAna).flush([mensagemDaAna]);
    anterioresDoRui.flush([mensagem(1)]);
    harness.detectChanges();

    expect(raiz.querySelector('h2')?.textContent).toContain('Ana');
    const textos = [...raiz.querySelectorAll('article p')].map((p) => p.textContent?.trim());
    expect(textos).toEqual(['Olá da Ana']);
  });

  it('a mensagem enviada não entra na conversa aberta entretanto (RC25-02)', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    http.expectOne(conversa).flush([mensagem(1)]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush(paginaComDuas('m-1'));
    harness.detectChanges();

    // Envia ao Rui e, antes da resposta, abre a conversa com a Ana.
    const campo = raiz.querySelector<HTMLTextAreaElement>('textarea')!;
    campo.value = 'Para o Rui';
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
    botao(raiz, 'Enviar mensagem').click();
    const envio = http.expectOne(base + '/mensagens');
    botao(raiz, 'Ana').click();
    http.expectOne(conversaAna).flush([mensagemDaAna]);
    harness.detectChanges();
    await Promise.resolve(); // O NgModel escreve no textarea na microtarefa seguinte.
    const novoCampo = raiz.querySelector('textarea')!;
    expect(novoCampo.value).toBe('');
    novoCampo.value = 'Rascunho para a Ana';
    novoCampo.dispatchEvent(new Event('input'));
    envio.flush({ ...mensagem(2, eu), conteudo: 'Para o Rui' });
    harness.detectChanges();

    // Sem pedir as recentes do Rui (o afterEach confirma que não há pedidos a mais).
    const textos = [...raiz.querySelectorAll('article p')].map((p) => p.textContent?.trim());
    expect(textos).toEqual(['Olá da Ana']);
    expect(raiz.textContent).not.toContain('Para o Rui');
    expect(novoCampo.value).toBe('Rascunho para a Ana');
  });

  it('abre a conversa pela ligação, 50 de cada vez, e carrega as anteriores com antesDe', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    const recentes = http.expectOne(conversa);
    expect(recentes.request.params.get('tamanho')).toBe('50');
    expect(recentes.request.params.has('antesDe')).toBeFalse();
    const cinquenta = Array.from({ length: 50 }, (_, i) => mensagem(i + 51));
    recentes.flush(cinquenta);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();
    expect(raiz.querySelector('h2')?.textContent).toContain('Rui');

    botao(raiz, 'Mensagens anteriores').click();
    const anteriores = http.expectOne(conversa);
    expect(anteriores.request.params.get('antesDe')).toBe('m-51');
    anteriores.flush([mensagem(1)]);
    harness.detectChanges();
    expect(raiz.querySelectorAll('article').length).toBe(51);
    expect(raiz.querySelector('article')?.textContent).toContain('Mensagem 1');
    expect(raiz.textContent).not.toContain('Mensagens anteriores');
  });

  it('envia só destinatarioId e conteudo e acrescenta a mensagem devolvida', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    http.expectOne(conversa).flush([]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();

    const campo = raiz.querySelector<HTMLTextAreaElement>('textarea')!;
    campo.value = '  Até amanhã  ';
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
    botao(raiz, 'Enviar mensagem').click();
    const envio = http.expectOne(base + '/mensagens');
    expect(envio.request.body).toEqual({ destinatarioId: outro, conteudo: 'Até amanhã' });
    envio.flush({ ...mensagem(2, eu), conteudo: 'Até amanhã' });
    // Depois do envio, pede as recentes; a devolvida não fica repetida.
    http.expectOne(conversa).flush([{ ...mensagem(2, eu), conteudo: 'Até amanhã' }]);
    // RC25-09: a primeira mensagem ao Rui (fora da lista) relê logo as conversas.
    http.expectOne(conversas).flush({
      total: 1,
      pagina: 1,
      tamanho: 20,
      conversas: [paginaComDuas('m-2').conversas[0]],
    });
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(raiz.textContent).not.toContain('Sem conversas.');
    // RC25-13: depois de enviar, o foco volta ao campo.
    expect(document.activeElement).toBe(raiz.querySelector('textarea'));
    expect(raiz.textContent).toContain('Tu');
    expect(raiz.textContent).toContain('Até amanhã');
    expect(raiz.querySelectorAll('article').length).toBe(1);
  });

  it('depois de enviar mostra a mensagem do outro chegada entre consultas, por ordem', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    const m1 = { ...mensagem(1), enviadoEm: '2026-11-20T10:00:00Z' };
    const m2 = { ...mensagem(2), enviadoEm: '2026-11-20T10:00:05Z' };
    const m3 = { ...mensagem(3, eu), enviadoEm: '2026-11-20T10:00:10Z' };
    http.expectOne(conversa).flush([m1]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();

    // Entretanto o Rui enviou m2; o utilizador envia m3 antes da consulta seguinte.
    const campo = raiz.querySelector<HTMLTextAreaElement>('textarea')!;
    campo.value = 'Mensagem 3';
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
    botao(raiz, 'Enviar mensagem').click();
    http.expectOne(base + '/mensagens').flush(m3);
    http.expectOne(conversa).flush([m1, m2, m3]);
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();

    const textos = [...raiz.querySelectorAll('article p')].map((p) => p.textContent?.trim());
    expect(textos).toEqual(['Mensagem 1', 'Mensagem 2', 'Mensagem 3']);
  });

  it('a consulta periódica junta as novas sem apagar o erro nem as anteriores', async () => {
    jasmine.clock().install();
    try {
      const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
      http.expectOne(conversa).flush([mensagem(1)]);
      http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
      http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
      harness.detectChanges();
      // Um envio recusado deixa o erro no ecrã.
      const campo = raiz.querySelector<HTMLTextAreaElement>('textarea')!;
      campo.value = 'Olá';
      campo.dispatchEvent(new Event('input'));
      harness.detectChanges();
      botao(raiz, 'Enviar mensagem').click();
      http
        .expectOne(base + '/mensagens')
        .flush(RESPOSTAS_API.destinatarioInvalido, { status: 400, statusText: 'Bad Request' });
      harness.detectChanges();

      jasmine.clock().tick(INTERVALO_CONSULTA_MS);
      http.expectOne(conversas).flush({
        total: 1,
        pagina: 1,
        tamanho: 20,
        conversas: [
          {
            outroUtilizadorId: outro,
            outroUtilizadorNome: 'Rui',
            ultimaMensagemId: 'm-2',
            ultimaMensagem: 'Mensagem 2',
            ultimaMensagemEm: '2026-11-20T10:01:00Z',
          },
        ],
      });
      http.expectOne(conversa).flush([mensagem(1), mensagem(2)]);
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain(
        RESPOSTAS_API.destinatarioInvalido.erro,
      );
      expect(raiz.querySelectorAll('article').length).toBe(2);
      expect(botao(raiz, 'Enviar mensagem').disabled).toBeFalse();
    } finally {
      jasmine.clock().uninstall();
    }
  });

  it('ordena pelo instante e não pelo texto quando as frações de segundo têm comprimentos diferentes', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    // A API corta os zeros finais: .12 é anterior a .1234567, mas o texto diria o contrário.
    const curta = { ...mensagem(1), enviadoEm: '2026-11-20T10:00:00.12Z' };
    const longa = { ...mensagem(2), enviadoEm: '2026-11-20T10:00:00.1234567Z' };
    http.expectOne(conversa).flush([longa, curta]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();

    // O envio junta a mensagem nova e reordena a lista toda.
    const campo = raiz.querySelector<HTMLTextAreaElement>('textarea')!;
    campo.value = 'Mensagem 3';
    campo.dispatchEvent(new Event('input'));
    harness.detectChanges();
    botao(raiz, 'Enviar mensagem').click();
    const m3 = { ...mensagem(3, eu), enviadoEm: '2026-11-20T10:00:01Z' };
    http.expectOne(base + '/mensagens').flush(m3);
    http.expectOne(conversa).flush([longa, curta, m3]);
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();

    const textos = [...raiz.querySelectorAll('article p')].map((p) => p.textContent?.trim());
    expect(textos).toEqual(['Mensagem 1', 'Mensagem 2', 'Mensagem 3']);
  });

  it('a consulta periódica pede as recentes da conversa aberta que não está na página vista', async () => {
    jasmine.clock().install();
    try {
      const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
      http.expectOne(conversa).flush([mensagem(1)]);
      http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
      // Página 2 de 2, sem a conversa aberta (subiu para a página 1 com uma mensagem nova).
      const outraConversa = {
        outroUtilizadorId: '44444444-4444-4444-8444-444444444444',
        outroUtilizadorNome: 'Ana',
        ultimaMensagemId: 'a-1',
        ultimaMensagem: 'Olá',
        ultimaMensagemEm: '2026-11-19T10:00:00Z',
      };
      http.expectOne(conversas).flush({ total: 21, pagina: 1, tamanho: 20, conversas: [] });
      harness.detectChanges();
      botao(raiz, 'Seguinte').click();
      await harness.fixture.whenStable();
      const pagina2 = http.expectOne(conversas);
      expect(pagina2.request.params.get('pagina')).toBe('2');
      pagina2.flush({ total: 21, pagina: 2, tamanho: 20, conversas: [outraConversa] });
      harness.detectChanges();

      jasmine.clock().tick(INTERVALO_CONSULTA_MS);
      http
        .expectOne(conversas)
        .flush({ total: 21, pagina: 2, tamanho: 20, conversas: [outraConversa] });
      http.expectOne(conversa).flush([mensagem(1), mensagem(2)]);
      harness.detectChanges();
      expect(raiz.querySelectorAll('article').length).toBe(2);
    } finally {
      jasmine.clock().uninstall();
    }
  });
  it('enviar vazio não chama a API, diz o que falta junto do campo e foca-o (RC28-10, RC25-13)', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    http.expectOne(conversa).flush([]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();
    expect(botao(raiz, 'Enviar mensagem').disabled).toBeFalse();
    botao(raiz, 'Enviar mensagem').click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(document.activeElement).toBe(raiz.querySelector('textarea'));
    expect(descricaoDoFoco()).toContain('Escreve a mensagem.');
    // As mensagens estão numa região viva: as que chegam pela consulta são lidas.
    expect(raiz.querySelector('[aria-live="polite"]')).not.toBeNull();
  });

  it('enquanto a lista e a conversa não chegam mostra «A carregar…» e não os estados vazios (RC25-15)', async () => {
    const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
    expect(raiz.textContent).toContain('A carregar as conversas…');
    expect(raiz.textContent).toContain('A carregar as mensagens…');
    expect(raiz.textContent).not.toContain('Sem conversas.');
    expect(raiz.textContent).not.toContain('Ainda não há mensagens');
    http.expectOne(conversa).flush([]);
    http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
    http.expectOne(conversas).flush({ total: 0, pagina: 1, tamanho: 20, conversas: [] });
    harness.detectChanges();
    expect(raiz.textContent).toContain('Sem conversas.');
    expect(raiz.textContent).toContain('Ainda não há mensagens nesta conversa.');
  });

  it('abrir uma conversa da lista põe-na no URL; mudar o destinatario com a página aberta abre a nova (RC25-14)', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    http.expectOne(conversas).flush(paginaComDuas('m-1'));
    harness.detectChanges();
    botao(raiz, 'Rui').click();
    await harness.fixture.whenStable();
    http.expectOne(conversa).flush([mensagem(1)]);
    expect(TestBed.inject(Router).url).toBe('/mensagens?destinatario=' + outro);

    // Uma notificação leva à Ana com a página já aberta: a conversa muda.
    await harness.navigateByUrl('/mensagens?destinatario=' + ana);
    http.expectOne(conversaAna).flush([mensagemDaAna]);
    http.expectOne(base + '/utilizadores/' + ana).flush({ id: ana, nome: 'Ana' });
    harness.detectChanges();
    expect(raiz.querySelector('h2')?.textContent).toContain('Ana');
    expect(raiz.textContent).toContain('Olá da Ana');
  });

  it('recentes cheias e sem nenhuma das mostradas recuperam as páginas intermédias conservando o histórico (RC25-11)', async () => {
    jasmine.clock().install();
    try {
      const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
      http.expectOne(conversa).flush([mensagem(1)]);
      http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
      http.expectOne(conversas).flush(paginaComDuas('m-1'));
      harness.detectChanges();
      // Entretanto chegaram mais de 50: a consulta vê outra última mensagem.
      jasmine.clock().tick(INTERVALO_CONSULTA_MS);
      http.expectOne(conversas).flush(paginaComDuas('m-200'));
      const pagina = (inicio: number, tamanho: number) =>
        Array.from({ length: tamanho }, (_, i) => ({
          ...mensagem(inicio + i),
          enviadoEm: new Date(Date.UTC(2026, 10, 21, 10, 0, inicio + i)).toISOString(),
        }));
      http.expectOne(conversa).flush(pagina(151, 50));
      for (const inicio of [101, 51, 1]) {
        const pedido = http.expectOne(conversa);
        expect(pedido.request.params.get('antesDe')).toBe('m-' + (inicio + 50));
        pedido.flush(pagina(inicio, 50));
      }
      harness.detectChanges();
      const textos = Array.from(raiz.querySelectorAll('article p'), (p) => p.textContent?.trim());
      expect(textos).toEqual(Array.from({ length: 200 }, (_, i) => 'Mensagem ' + (i + 1)));
      expect(raiz.textContent).not.toContain('Mensagens anteriores');
    } finally {
      jasmine.clock().uninstall();
    }
  });

  it('uma conversa inicialmente vazia conserva o histórico numa falha intermédia e volta a pedir o cursor', async () => {
    jasmine.clock().install();
    try {
      const { harness, raiz } = await abrir('/mensagens?destinatario=' + outro);
      http.expectOne(conversa).flush([]);
      http.expectOne(base + '/utilizadores/' + outro).flush({ id: outro, nome: 'Rui' });
      http.expectOne(conversas).flush({ pagina: 1, tamanho: 20, total: 0, conversas: [] });
      const janela = Array.from({ length: 50 }, (_, i) => mensagem(11 + i));
      jasmine.clock().tick(INTERVALO_CONSULTA_MS);
      http.expectOne(conversas).flush(paginaComDuas('m-60'));
      http.expectOne(conversa).flush(janela);
      http
        .expectOne(conversa)
        .flush({ erro: 'Indisponível' }, { status: 503, statusText: 'Indisponível' });
      harness.detectChanges();
      expect(raiz.querySelectorAll('article').length).toBe(0);
      jasmine.clock().tick(INTERVALO_CONSULTA_MS);
      http.expectOne(conversas).flush(paginaComDuas('m-60'));
      http.expectOne(conversa).flush(janela);
      const anterior = http.expectOne(conversa);
      expect(anterior.request.params.get('antesDe')).toBe('m-11');
      anterior.flush(Array.from({ length: 10 }, (_, i) => mensagem(i + 1)));
      harness.detectChanges();
      expect(Array.from(raiz.querySelectorAll('article p'), (t) => t.textContent?.trim())).toEqual(
        Array.from({ length: 60 }, (_, i) => 'Mensagem ' + (i + 1)),
      );
    } finally {
      jasmine.clock().uninstall();
    }
  });

  it('«Recuar» para o URL sem destinatário fecha a conversa (RV66-03)', async () => {
    const { harness, raiz } = await abrir('/mensagens');
    http.expectOne(conversas).flush(paginaComDuas('m-1'));
    harness.detectChanges();
    botao(raiz, 'Rui').click();
    http.expectOne(conversa).flush([mensagem(1)]);
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(raiz.querySelector('article')).not.toBeNull();
    await harness.navigateByUrl('/mensagens');
    harness.detectChanges();
    expect(raiz.querySelector('article')).toBeNull();
    expect(raiz.querySelector('textarea')).toBeNull();
  });
});
