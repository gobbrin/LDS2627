import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { NotificacaoUiService } from '../../core/notificacao-ui.service';
import { SessaoService } from '../../core/sessao.service';
import { PerfilPublico } from '../../shared/models/perfil';
import { PerfilPublicoPage } from './perfil-publico.page';

describe('I070 — perfil de outro utilizador (UC-F001-10)', () => {
  const base = 'http://localhost:5100/api/v1';
  const OUTRO_1 = '66666666-6666-4666-8666-666666666661';
  const OUTRO_2 = '66666666-6666-4666-8666-666666666662';
  const urlPublico = (id: string) => `${base}/utilizadores/${id}`;
  const publico = (alteracoes: Partial<PerfilPublico> = {}): PerfilPublico => ({
    id: OUTRO_1,
    nome: 'Bruno Costa',
    curso: 'Engenharia Civil',
    instituicao: 'ISEP',
    ligacoesExternas: [{ id: 'l1', url: 'https://exemplo.pt/bruno', descricao: 'Portefólio' }],
    classificacaoMedia: 4.5,
    totalAvaliacoes: 2,
    ...alteracoes,
  });
  let http: HttpTestingController;
  let ui: NotificacaoUiService;

  async function abrir(id = OUTRO_1) {
    const harness = await RouterTestingHarness.create();
    const pagina = await harness.navigateByUrl(`/utilizadores/${id}`, PerfilPublicoPage);
    harness.detectChanges();
    return { harness, pagina, raiz: harness.routeNativeElement as HTMLElement };
  }
  const urlMinha = (id: string) => `${base}/avaliacoes/utilizadores/${id}/minha`;
  const urlComum = (id: string) => `${base}/avaliacoes/utilizadores/${id}/viagem-comum`;
  const naoEncontrado = { status: 404, statusText: 'Not Found' };
  /**
   * RC27-D1: o perfil de outra pessoa lê `/minha` e, com 404, `/viagem-comum`. Nos testes que não
   * são de avaliação, as duas respondem 404 (sem avaliação e sem viagem em comum).
   */
  function semAvaliacaoNemViagem(id = OUTRO_1) {
    http
      .expectOne(urlMinha(id))
      .flush({ erro: 'Não existe uma avaliação sua para este utilizador.' }, naoEncontrado);
    http
      .expectOne(urlComum(id))
      .flush({ erro: 'Não há uma viagem concluída em comum com este utilizador.' }, naoEncontrado);
  }
  /** Abre o perfil e responde ao `GET utilizadores/{id}`; a avaliação fica por responder. */
  async function abrirPerfil(resposta: object) {
    const aberto = await abrir();
    http.expectOne(urlPublico(OUTRO_1)).flush(resposta);
    aberto.harness.detectChanges();
    return aberto;
  }
  async function abrirCom(resposta: object) {
    const aberto = await abrirPerfil(resposta);
    semAvaliacaoNemViagem();
    aberto.harness.detectChanges();
    return aberto;
  }
  const botao = (raiz: HTMLElement, texto: string) =>
    [...raiz.querySelectorAll('button')].find((b) => b.textContent?.includes(texto));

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
    ui = TestBed.inject(NotificacaoUiService);
    TestBed.inject(SessaoService).iniciar({
      accessToken: `a.${btoa(JSON.stringify({ sub: 'aluno-1', exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
  });
  afterEach(() => {
    http.verify();
    TestBed.resetTestingModule();
    sessionStorage.clear();
  });

  it('apresenta os campos públicos de P-10 (RF-F001-17, RF-F001-19)', async () => {
    const { raiz } = await abrirCom(publico());
    for (const valor of ['Bruno Costa', 'Engenharia Civil', 'ISEP', 'Portefólio', '4,5 / 5'])
      expect(raiz.textContent).toContain(valor);
  });

  it('não apresenta o email, mesmo que a resposta o trouxesse (P-10)', async () => {
    const { raiz } = await abrirCom({ ...publico(), email: 'bruno@isep.ipp.pt' });
    expect(raiz.textContent).not.toContain('bruno@isep.ipp.pt');
    expect(raiz.textContent).not.toContain('Email');
  });

  it('é só de leitura: não oferece edição', async () => {
    const { raiz } = await abrirCom(publico());
    expect(botao(raiz, 'Editar')).toBeUndefined();
    expect(raiz.querySelector('input, form')).toBeNull();
  });

  it('abre as ligações noutra janela, sem acesso à origem', async () => {
    const { raiz } = await abrirCom(publico());
    const ligacao = raiz.querySelector<HTMLAnchorElement>('.ligacoes a');
    expect(ligacao?.href).toBe('https://exemplo.pt/bruno');
    expect(ligacao?.target).toBe('_blank');
    expect(ligacao?.rel).toBe('noopener noreferrer');
  });

  it('indica os dados em falta e «sem avaliações» (RF-F007-10)', async () => {
    const { raiz } = await abrirCom(
      publico({
        curso: null,
        instituicao: null,
        ligacoesExternas: [],
        classificacaoMedia: null,
        totalAvaliacoes: 0,
      }),
    );
    for (const texto of ['Não indicado', 'Não indicada', 'Sem ligações externas', 'Sem avaliações'])
      expect(raiz.textContent).toContain(texto);
  });

  it('mostra o estado de carregamento até chegar a resposta', async () => {
    const { harness, raiz } = await abrir();
    expect(raiz.querySelector('[role="status"]')?.textContent).toContain('A carregar');
    http.expectOne(urlPublico(OUTRO_1)).flush(publico());
    harness.detectChanges();
    semAvaliacaoNemViagem();
    harness.detectChanges();
    expect(raiz.querySelector('[role="status"]')).toBeNull();
  });

  it('informa que o perfil não foi encontrado, sem oferecer repetição (E1)', async () => {
    const { harness, raiz } = await abrir();
    http
      .expectOne(urlPublico(OUTRO_1))
      .flush({ erro: 'Utilizador não encontrado.' }, { status: 404, statusText: 'Not Found' });
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('Perfil não encontrado.');
    expect(botao(raiz, 'Tentar novamente')).toBeUndefined();
    expect(raiz.querySelector('a[href="/inicio"]')).not.toBeNull();
    expect(ui.mensagem()).toBeNull();
  });

  it('um identificador mal formado diz o mesmo, sem chamar a API', async () => {
    const { harness, raiz } = await abrir('nao-e-guid');
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('Perfil não encontrado.');
  });

  it('noutro erro mostra-o só na página e permite repetir', async () => {
    const { harness, raiz } = await abrir();
    http
      .expectOne(urlPublico(OUTRO_1))
      .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown' });
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('contactar o servidor');
    expect(ui.mensagem()).toBeNull();
    botao(raiz, 'Tentar novamente')?.click();
    harness.detectChanges();
    expect(raiz.querySelector('[role="status"]')).not.toBeNull();
    http.expectOne(urlPublico(OUTRO_1)).flush(publico());
    harness.detectChanges();
    semAvaliacaoNemViagem();
    harness.detectChanges();
    expect(raiz.textContent).toContain('Bruno Costa');
    expect(raiz.querySelector('[role="alert"]')).toBeNull();
  });

  it('ao mudar de pessoa na mesma página, ignora a resposta anterior', async () => {
    const { harness, raiz } = await abrir();
    const anterior = http.expectOne(urlPublico(OUTRO_1));
    await harness.navigateByUrl(`/utilizadores/${OUTRO_2}`);
    harness.detectChanges();
    expect(anterior.cancelled).toBeTrue();
    http.expectOne(urlPublico(OUTRO_2)).flush(publico({ id: OUTRO_2, nome: 'Carla Dias' }));
    harness.detectChanges();
    semAvaliacaoNemViagem(OUTRO_2);
    harness.detectChanges();
    expect(raiz.textContent).toContain('Carla Dias');
    expect(raiz.textContent).not.toContain('Bruno Costa');
  });

  it('sem sessão manda para a entrada e guarda o destino', async () => {
    TestBed.inject(SessaoService).terminar();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/utilizadores/${OUTRO_1}`);
    expect(TestBed.inject(Router).url).toBe(`/entrar?regresso=%2Futilizadores%2F${OUTRO_1}`);
  });

  /** RC27-D1 (UC-F007-01 a 03): avaliar a outra pessoa a partir do perfil dela. */
  describe('avaliação dada no perfil (RC27-D1)', () => {
    const urlResumo = `${base}/avaliacoes/utilizadores/${OUTRO_1}`;

    /** Escolhe o valor no seletor (as opções são 1 a 5, por ordem). */
    async function escolherValor(harness: RouterTestingHarness, raiz: HTMLElement, valor: number) {
      await harness.fixture.whenStable();
      const select = raiz.querySelector<HTMLSelectElement>('select[name="classificacao"]')!;
      select.selectedIndex = valor - 1;
      select.dispatchEvent(new Event('change'));
      harness.detectChanges();
    }

    it('com avaliação própria mostra-a, altera-a com PUT e atualiza a média e o número', async () => {
      const { harness, raiz } = await abrirPerfil(
        publico({ classificacaoMedia: 3, totalAvaliacoes: 1 }),
      );
      http.expectOne(urlMinha(OUTRO_1)).flush({ classificacao: 3, data: '2026-11-15T10:00:00Z' });
      harness.detectChanges();
      expect(raiz.textContent).toContain('A tua avaliação: 3 de 5');
      expect(raiz.textContent).toContain('3,0 / 5 (1 avaliação)');

      await escolherValor(harness, raiz, 5);
      botao(raiz, 'Alterar avaliação')!.click();
      const alterar = http.expectOne(urlResumo);
      expect(alterar.request.method).toBe('PUT');
      expect(alterar.request.body).toEqual({ classificacao: 5 });
      alterar.flush({ classificacao: 5, data: '2026-11-15T10:00:00Z' });
      const resumo = http.expectOne((r) => r.method === 'GET' && r.url === urlResumo);
      resumo.flush({ classificacaoMedia: 5, totalAvaliacoes: 1 });
      harness.detectChanges();

      expect(raiz.textContent).toContain('A tua avaliação: 5 de 5');
      expect(raiz.textContent).toContain('5,0 / 5 (1 avaliação)');
      expect(raiz.textContent).toContain('Avaliação guardada.');
    });

    it('sem avaliação e com viagem em comum cria-a com POST e o viagemId, e atualiza o número', async () => {
      const { harness, raiz } = await abrirPerfil(publico());
      http
        .expectOne(urlMinha(OUTRO_1))
        .flush({ erro: 'Não existe uma avaliação sua para este utilizador.' }, naoEncontrado);
      http.expectOne(urlComum(OUTRO_1)).flush({ viagemId: 'viagem-comum-1' });
      harness.detectChanges();
      expect(raiz.textContent).toContain('Ainda não avaliaste esta pessoa.');

      await escolherValor(harness, raiz, 4);
      botao(raiz, 'Publicar avaliação')!.click();
      const criar = http.expectOne(`${base}/avaliacoes`);
      expect(criar.request.method).toBe('POST');
      expect(criar.request.body).toEqual({
        viagemId: 'viagem-comum-1',
        avaliadoId: OUTRO_1,
        classificacao: 4,
      });
      criar.flush({ classificacao: 4, data: '2026-11-26T10:00:00Z' });
      http.expectOne(urlResumo).flush({ classificacaoMedia: 4.3, totalAvaliacoes: 3 });
      harness.detectChanges();

      expect(raiz.textContent).toContain('A tua avaliação: 4 de 5');
      expect(raiz.textContent).toContain('4,3 / 5 (3 avaliações)');
      expect(botao(raiz, 'Alterar avaliação')).toBeDefined();
    });

    it('sem avaliação nem viagem concluída em comum não mostra o controlo', async () => {
      const { raiz } = await abrirCom(publico());
      expect(raiz.querySelector('select, form')).toBeNull();
      expect(raiz.textContent).toContain('Só podes avaliar esta pessoa depois de viajarem juntos.');
    });

    it('uma falha de /minha que não é 404 mostra o erro com repetir, nunca «ainda não avaliaste»', async () => {
      const { harness, raiz } = await abrirPerfil(publico());
      http
        .expectOne(urlMinha(OUTRO_1))
        .flush({ erro: 'Erro interno do servidor.' }, { status: 500, statusText: 'Erro' });
      harness.detectChanges();
      // O interceptor troca o texto de um 500 por uma mensagem genérica.
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
        'Ocorreu um erro no servidor.',
      );
      expect(raiz.textContent).not.toContain('Ainda não avaliaste');
      expect(raiz.querySelector('form')).toBeNull();
      http.expectNone(urlComum(OUTRO_1));

      botao(raiz, 'Tentar novamente')!.click();
      http.expectOne(urlMinha(OUTRO_1)).flush({ classificacao: 2, data: '2026-11-15T10:00:00Z' });
      harness.detectChanges();
      expect(raiz.textContent).toContain('A tua avaliação: 2 de 5');
      expect(raiz.querySelector('[role="alert"]')).toBeNull();
    });

    it('uma falha de /viagem-comum que não é 404 também mostra o erro com repetir', async () => {
      const { harness, raiz } = await abrirPerfil(publico());
      http
        .expectOne(urlMinha(OUTRO_1))
        .flush({ erro: 'Não existe uma avaliação sua para este utilizador.' }, naoEncontrado);
      http
        .expectOne(urlComum(OUTRO_1))
        .error(new ProgressEvent('error'), { status: 0, statusText: 'Unknown' });
      harness.detectChanges();
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain('contactar o servidor');
      expect(raiz.textContent).not.toContain('Ainda não avaliaste');
      expect(botao(raiz, 'Tentar novamente')).toBeDefined();
    });

    it('no próprio perfil não aparece nem pede /minha', async () => {
      TestBed.inject(SessaoService).iniciar({
        accessToken: `a.${btoa(JSON.stringify({ sub: OUTRO_1, exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
        expiresIn: 3600,
      });
      const { raiz } = await abrirPerfil(publico());
      http.expectNone(urlMinha(OUTRO_1));
      expect(raiz.textContent).not.toContain('A tua avaliação');
    });
  });
});
