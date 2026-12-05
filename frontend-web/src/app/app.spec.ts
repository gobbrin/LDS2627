import { TestBed } from '@angular/core/testing';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { App } from './app';
import { routes } from './app.routes';
import { CONFIGURACAO } from './core/configuracao';
import { SessaoService } from './core/sessao.service';
import { autenticacaoInterceptor, erroInterceptor } from './core/interceptors';
import { LoginPage } from './features/autenticacao/login.page';
import { PerfilPage } from './features/perfil/perfil.page';
import { InicioPage } from './features/inicio/inicio.page';
import { NotificacaoUiService } from './core/notificacao-ui.service';
import { RESPOSTAS_API } from '../testing/respostas-api';
import { TempoRealService } from './core/tempo-real.service';

describe('I069 — interface', () => {
  const base = 'http://localhost:5100/api/v1';
  const perfil = {
    id: 'aluno-1',
    nome: 'Ana Silva',
    email: 'ana@alunos.test',
    emailConfirmado: true,
    curso: null,
    instituicao: null,
    criadoEm: '2026-11-01',
    ligacoesExternas: [],
    classificacaoMedia: null,
    totalAvaliacoes: 0,
  };
  function iniciar() {
    TestBed.inject(SessaoService).iniciar({
      accessToken: `a.${btoa(JSON.stringify({ sub: 'aluno-1', exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
  }
  async function appComSessao() {
    iniciar();
    const f = TestBed.createComponent(App);
    f.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(base + '/autenticacao/me').flush({ id: 'aluno-1' });
    await TestBed.inject(Router).navigateByUrl('/inicio');
    await f.whenStable();
    return { f, http };
  }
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
  });
  afterEach(() => {
    const http = TestBed.inject(HttpTestingController);
    // Com sessão, o tempo real (I075) pede um bilhete do hub; aqui só interessa a interface.
    http.match(base + '/autenticacao/bilhete-hub');
    // Com sessão, cada navegação pede o contador do menu; só os testes do contador o leem.
    http.match((r) => r.url === base + '/notificacoes' && r.params.get('tamanhoPagina') === '1');
    http.verify();
    TestBed.resetTestingModule();
    sessionStorage.clear();
  });

  describe('Contador de notificações por ler (I075)', () => {
    it('cada aviso do tempo real atualiza o número no menu', async () => {
      const { f, http } = await appComSessao();
      // Descarta o pedido da navegação para /inicio; interessa o que segue o aviso.
      http.match((r) => r.url === base + '/notificacoes');
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      const pedido = http.expectOne((r) => r.url === base + '/notificacoes');
      expect(pedido.request.params.get('pagina')).toBe('1');
      expect(pedido.request.params.get('tamanhoPagina')).toBe('1');
      pedido.flush({
        itens: [],
        pagina: 1,
        tamanhoPagina: 1,
        total: 3,
        totalPaginas: 3,
        naoLidas: 3,
      });
      f.detectChanges();
      const ligacao = (f.nativeElement as HTMLElement).querySelector('a[href="/notificacoes"]');
      expect(ligacao?.getAttribute('aria-label')).toBe('Notificações, 3 por ler');
      expect(ligacao?.textContent).toContain('3');
    });
    it('com sessão e sem hub, a navegação pede o número uma vez', async () => {
      const { f, http } = await appComSessao();
      // Nenhum aviso do hub: o número vem da navegação para /inicio.
      const pedido = http.expectOne((r) => r.url === base + '/notificacoes');
      expect(pedido.request.params.get('pagina')).toBe('1');
      expect(pedido.request.params.get('tamanhoPagina')).toBe('1');
      pedido.flush({
        itens: [],
        pagina: 1,
        tamanhoPagina: 1,
        total: 2,
        totalPaginas: 2,
        naoLidas: 2,
      });
      f.detectChanges();
      const ligacao = (f.nativeElement as HTMLElement).querySelector('a[href="/notificacoes"]');
      expect(ligacao?.getAttribute('aria-label')).toBe('Notificações, 2 por ler');
    });
    it('sem sessão não pede o número', () => {
      const f = TestBed.createComponent(App);
      f.detectChanges();
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      TestBed.inject(HttpTestingController).expectNone((r) => r.url === base + '/notificacoes');
    });
  });

  describe('Páginas, navegação e sessão', () => {
    it('redireciona uma ligação direta protegida para login preservando o regresso', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/perfil', LoginPage);
      expect(TestBed.inject(Router).url).toBe('/entrar?regresso=%2Fperfil');
      expect(harness.routeNativeElement?.textContent).toContain('Email académico');
    });
    it('envia visitantes autenticados para início e apresenta uma página 404', async () => {
      iniciar();
      const h = await RouterTestingHarness.create();
      await h.navigateByUrl('/entrar', InicioPage);
      expect(TestBed.inject(Router).url).toBe('/inicio');
      await h.navigateByUrl('/desconhecida');
      expect(h.routeNativeElement?.textContent).toContain('Este caminho não existe');
    });
    it('valida campos vazios e não envia credenciais inválidas', async () => {
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl('/entrar', LoginPage);
      page.entrar();
      h.detectChanges();
      expect(h.routeNativeElement?.textContent).toContain('Indica o teu email académico');
      expect(h.routeNativeElement?.textContent).toContain('Indica a tua palavra-passe');
      TestBed.inject(HttpTestingController).expectNone(base + '/autenticacao/login');
    });
    it('mostra o erro { erro } da API e limpa a palavra-passe', async () => {
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl('/entrar', LoginPage);
      page.formulario.setValue({ email: 'ana@alunos.test', password: 'teste' });
      page.entrar();
      page.entrar();
      const http = TestBed.inject(HttpTestingController),
        req = http.expectOne(base + '/autenticacao/login');
      req.flush(RESPOSTAS_API.pedidoInvalido, { status: 400, statusText: 'Bad Request' });
      h.detectChanges();
      expect(page.aEntrar()).toBeFalse();
      expect(page.formulario.controls.password.value).toBe('');
      expect(h.routeNativeElement?.textContent).toContain(RESPOSTAS_API.pedidoInvalido.erro);
    });
    it('conclui login e navega sem persistir a palavra-passe', async () => {
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl('/entrar', LoginPage);
      page.formulario.setValue({ email: 'ana@alunos.test', password: 'segredo-de-teste' });
      page.entrar();
      const http = TestBed.inject(HttpTestingController);
      http.expectOne(base + '/autenticacao/login').flush({
        accessToken: `a.${btoa(JSON.stringify({ sub: 'aluno-1', exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
        expiresIn: 3600,
      });
      await h.fixture.whenStable();
      expect(TestBed.inject(Router).url).toBe('/inicio');
      expect(JSON.stringify(sessionStorage)).not.toContain('segredo-de-teste');
    });
    it('limpa a notificação ao navegar, exceto a que antecede um redirecionamento', async () => {
      const ui = TestBed.inject(NotificacaoUiService),
        router = TestBed.inject(Router);
      ui.erro('Antiga');
      await router.navigateByUrl('/entrar');
      expect(ui.mensagem()).toBeNull();
      ui.sucesso('Sessão terminada.', { manterAoNavegar: true });
      await router.navigateByUrl('/');
      expect(ui.mensagem()?.texto).toBe('Sessão terminada.');
      await router.navigateByUrl('/entrar');
      expect(ui.mensagem()).toBeNull();
    });
    it('o atalho de acessibilidade foca o conteúdo sem sair da página', async () => {
      const f = TestBed.createComponent(App);
      f.detectChanges();
      await TestBed.inject(Router).navigateByUrl('/entrar');
      await f.whenStable();
      f.nativeElement.querySelector('.skip-link').click();
      expect(document.activeElement?.id).toBe('conteudo');
      expect(TestBed.inject(Router).url).toBe('/entrar');
    });
    it('RC28-06: a primeira página não move o foco; as seguintes levam-no ao conteúdo', async () => {
      const f = TestBed.createComponent(App);
      f.detectChanges();
      const router = TestBed.inject(Router);
      await router.navigateByUrl('/');
      await f.whenStable();
      // Ao abrir a aplicação, o foco fica no início, antes do «Saltar para o conteúdo».
      expect(document.activeElement?.id).not.toBe('conteudo');
      // Uma ligação que leva a outra página e sai do ecrã: o foco não fica perdido no body.
      f.nativeElement.querySelector('a[href="/entrar"]').focus();
      await router.navigateByUrl('/entrar');
      await f.whenStable();
      expect(document.activeElement?.id).toBe('conteudo');
      await router.navigateByUrl('/registo');
      await f.whenStable();
      expect(document.activeElement?.id).toBe('conteudo');
    });
    it('apresenta carregamento, perfil e estados sem dados opcionais', async () => {
      iniciar();
      const h = await RouterTestingHarness.create();
      await h.navigateByUrl('/perfil', PerfilPage);
      expect(h.routeNativeElement?.textContent).toContain('A carregar');
      TestBed.inject(HttpTestingController)
        .expectOne(base + '/utilizadores/me')
        .flush(perfil);
      h.detectChanges();
      expect(h.routeNativeElement?.textContent).toContain('Ana Silva');
      expect(h.routeNativeElement?.textContent).toContain('Não indicado');
      expect(h.routeNativeElement?.textContent).toContain('Sem avaliações');
    });
    it('permite repetir a consulta após erro de rede', async () => {
      iniciar();
      const h = await RouterTestingHarness.create();
      const page = await h.navigateByUrl('/perfil', PerfilPage),
        http = TestBed.inject(HttpTestingController);
      page.carregar();
      http.expectOne(base + '/utilizadores/me').error(new ProgressEvent('error'));
      h.detectChanges();
      expect(h.routeNativeElement?.textContent).toContain('Tentar novamente');
      page.carregar();
      http
        .expectOne(base + '/utilizadores/me')
        .flush({ ...perfil, curso: 'Informática', instituicao: 'IPCA', classificacaoMedia: 4.5 });
      h.detectChanges();
      expect(h.routeNativeElement?.textContent).toContain('4,5 / 5');
    });
    it('apresenta navegação pública e notificações acessíveis', async () => {
      const f = TestBed.createComponent(App);
      f.detectChanges();
      await TestBed.inject(Router).navigateByUrl('/');
      await f.whenStable();
      expect(f.nativeElement.textContent).toContain('Entrar na comunidade');
      expect(f.nativeElement.querySelector('nav')).toBeNull();
      TestBed.inject(NotificacaoUiService).erro('Falha de ligação');
      f.detectChanges();
      expect(f.nativeElement.querySelector('[role="alert"]').textContent).toContain('Falha');
      f.nativeElement.querySelector('[aria-label="Fechar mensagem"]').click();
      f.detectChanges();
      // A região viva fica na página (RC21-23), mas vazia.
      expect(f.nativeElement.querySelector('main > [role="alert"]').textContent.trim()).toBe('');
      expect(f.nativeElement.querySelector('main > [role="alert"] .notice')).toBeNull();
    });
    it('RC21-23: as regiões vivas existem antes da mensagem e só o texto muda', async () => {
      const f = TestBed.createComponent(App);
      f.detectChanges();
      await TestBed.inject(Router).navigateByUrl('/');
      await f.whenStable();
      const estado = f.nativeElement.querySelector('main > [role="status"]') as HTMLElement;
      const alerta = f.nativeElement.querySelector('main > [role="alert"]') as HTMLElement;
      expect(estado).not.toBeNull();
      expect(alerta).not.toBeNull();
      expect(estado.textContent?.trim()).toBe('');
      TestBed.inject(NotificacaoUiService).sucesso('Perfil atualizado.');
      f.detectChanges();
      expect(f.nativeElement.querySelector('main > [role="status"]')).toBe(estado);
      expect(estado.textContent).toContain('Perfil atualizado.');
      expect(alerta.textContent?.trim()).toBe('');
    });
    it('valida a sessão restaurada e termina-a pelo botão do cabeçalho', async () => {
      iniciar();
      const f = TestBed.createComponent(App);
      f.detectChanges();
      const http = TestBed.inject(HttpTestingController);
      http.expectOne(base + '/autenticacao/me').flush({ id: 'aluno-1' });
      await TestBed.inject(Router).navigateByUrl('/inicio');
      await f.whenStable();
      expect(f.nativeElement.querySelector('nav').textContent).toContain('Perfil');
      f.componentInstance.sair();
      f.componentInstance.sair();
      http
        .expectOne(base + '/autenticacao/logout')
        .flush(null, { status: 204, statusText: 'No Content' });
      f.detectChanges();
      await f.whenStable();
      expect(TestBed.inject(SessaoService).autenticado()).toBeFalse();
      expect(TestBed.inject(Router).url).toBe('/');
      expect(TestBed.inject(NotificacaoUiService).mensagem()?.texto).toBe('Sessão terminada.');
    });
    it('sem ligação ao servidor termina localmente e mostra a página inicial (UC-F001-05 E1)', async () => {
      const { f, http } = await appComSessao();
      f.componentInstance.sair();
      http.expectOne(base + '/autenticacao/logout').error(new ProgressEvent('error'));
      f.detectChanges();
      await f.whenStable();
      expect(TestBed.inject(SessaoService).autenticado()).toBeFalse();
      expect(TestBed.inject(Router).url).toBe('/');
      expect(TestBed.inject(NotificacaoUiService).mensagem()?.texto).toContain(
        'não confirmou a revogação',
      );
    });
    it('se o servidor já não reconhecia a sessão mostra a entrada (UC-F001-05 A1)', async () => {
      const { f, http } = await appComSessao();
      f.componentInstance.sair();
      http
        .expectOne(base + '/autenticacao/logout')
        .flush(null, { status: 401, statusText: 'Unauthorized' });
      f.detectChanges();
      await f.whenStable();
      expect(TestBed.inject(SessaoService).autenticado()).toBeFalse();
      expect(TestBed.inject(Router).url).toBe('/entrar');
      expect(TestBed.inject(NotificacaoUiService).mensagem()?.texto).toBe(
        'A sessão já não estava ativa.',
      );
    });
    it('depois de sair, uma nova sessão que expira volta a mostrar a entrada', async () => {
      const { f, http } = await appComSessao();
      const router = TestBed.inject(Router);
      f.componentInstance.sair();
      http
        .expectOne(base + '/autenticacao/logout')
        .flush(null, { status: 204, statusText: 'No Content' });
      f.detectChanges();
      await f.whenStable();
      expect(router.url).toBe('/');
      iniciar();
      f.detectChanges();
      await router.navigateByUrl('/inicio');
      await f.whenStable();
      TestBed.inject(SessaoService).terminar();
      f.detectChanges();
      await f.whenStable();
      expect(router.url).toBe('/entrar');
    });
    it('remove a página protegida quando a sessão é terminada', async () => {
      iniciar();
      const f = TestBed.createComponent(App);
      f.detectChanges();
      TestBed.inject(HttpTestingController)
        .expectOne(base + '/autenticacao/me')
        .flush({ id: 'aluno-1' });
      await TestBed.inject(Router).navigateByUrl('/inicio');
      await f.whenStable();
      TestBed.inject(SessaoService).terminar();
      f.detectChanges();
      await f.whenStable();
      expect(TestBed.inject(Router).url).toBe('/entrar');
    });
  });
});
