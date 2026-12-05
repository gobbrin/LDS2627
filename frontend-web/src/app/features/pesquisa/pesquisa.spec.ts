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
import { TempoRealService } from '../../core/tempo-real.service';
import { formatarDia, formatarHora } from '../../shared/datas';
import { RotaDaViagem } from '../../shared/models/rota';
import { RESPOSTAS_API } from '../../../testing/respostas-api';
import { DetalhesViagem } from '../../shared/models/viagem';
import { ViagemEncontrada } from '../../shared/models/pesquisa';
import { DetalhePage } from './detalhe.page';

describe('I072 — pesquisa, detalhe, rota e custo', () => {
  const base = 'http://localhost:5100/api/v1';
  const id = '22222222-2222-4222-8222-222222222222';
  const urlPesquisa = base + '/pesquisa/viagens';
  const futuro = new Date(Date.now() + 7 * 24 * 3600 * 1000).toISOString();
  let http: HttpTestingController;

  const encontrada = (): ViagemEncontrada => ({
    id,
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: futuro,
    lugaresDisponiveis: 2,
    distanciaKm: 52.4,
    duracaoMinutos: 75,
    pontosAdicionais: 1,
    condutor: { id: 'condutor-1', nome: 'Ana Silva', classificacaoMedia: 4.5 },
  });
  const detalhe = (): DetalhesViagem => ({
    ...encontrada(),
    lugaresOferecidos: 3,
    estado: 'Ativa',
    condutorId: 'condutor-1',
    estimativaCusto: {
      distanciaKm: 52.4,
      precoPorKm: 0.2,
      passageirosAceites: 1,
      custoTotalEstimado: 10,
      custoPorParticipante: 5,
      totalParticipantes: 2,
      moeda: 'EUR',
      indicativo: true,
    },
    estimativaIndisponivelMotivo: null,
    minhaParticipacao: null,
  });
  const rota = (): RotaDaViagem => ({
    pontosOrdenados: [
      { ordem: 0, tipo: 'Origem', local: 'Porto', latitude: 41.15, longitude: -8.61 },
      { ordem: 1, tipo: 'DestinoViagem', local: 'Felgueiras', latitude: 41.36, longitude: -8.2 },
    ],
    distanciaTotalKm: 52.4,
    duracaoTotalMinutos: 75,
    geometria: [
      [41.15, -8.61],
      [41.36, -8.2],
    ],
    geometriaAproximada: true,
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
    // O detalhe ouve o tempo real, que pede um bilhete do hub; não interessa a estes testes.
    http.match(base + '/autenticacao/bilhete-hub');
    http.verify();
    TestBed.inject(SessaoService).terminar();
  });

  async function abrir(url: string) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    harness.detectChanges();
    return { harness, raiz: harness.routeNativeElement as HTMLElement };
  }
  function preencher(raiz: HTMLElement, campo: string, valor: string) {
    const input = raiz.querySelector<HTMLInputElement>(`#${campo}`)!;
    input.value = valor;
    input.dispatchEvent(new Event('input'));
  }

  describe('pesquisa', () => {
    it('envia só os filtros preenchidos e mostra os resultados', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      preencher(raiz, 'origem', '  Porto ');
      preencher(raiz, 'data', '2030-05-10');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.textContent).toContain('A pesquisar viagens');

      const pedido = http.expectOne((r) => r.url === urlPesquisa);
      expect(pedido.request.params.get('origem')).toBe('Porto');
      expect(pedido.request.params.get('data')).toBe('2030-05-10');
      expect(pedido.request.params.has('destino')).toBeFalse();
      expect(pedido.request.params.has('hora')).toBeFalse();
      expect(pedido.request.params.get('pagina')).toBe('1');
      pedido.flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();

      expect(raiz.textContent).toContain('1 viagem encontrada');
      expect(raiz.textContent).toContain('Ana Silva');
      expect(raiz.textContent).toContain('Classificação 4,5');
      expect(raiz.textContent).toContain('52,4 km');
      expect(raiz.querySelector('.resultados a')?.getAttribute('href')).toBe(`/pesquisa/${id}`);
    });

    it('mostra os pontos adicionais e a ligação ao perfil do condutor (RC23-01, RF-F003-03/04)', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();

      expect(raiz.textContent).toContain('1 ponto adicional');
      const perfil = raiz.querySelector<HTMLAnchorElement>(
        '.resultados a[href="/utilizadores/condutor-1"]',
      );
      expect(perfil?.textContent).toBe('Ana Silva');
    });

    it('sem filtros e sem resultados diz que não há viagens (RC23-09)', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 0, pagina: 1, tamanho: 20, viagens: [] });
      harness.detectChanges();
      expect(raiz.textContent).toContain('Não há viagens disponíveis neste momento.');
      expect(raiz.textContent).not.toContain('corresponde aos filtros');
    });

    it('com filtros e sem resultados sugere mudar os filtros (RC23-09, UC-F003-01 E2)', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      preencher(raiz, 'destino', 'Braga');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 0, pagina: 1, tamanho: 20, viagens: [] });
      harness.detectChanges();
      expect(raiz.querySelector('[role=status]')?.textContent).toContain(
        'Nenhuma viagem corresponde aos filtros. Experimenta mudar ou limpar os filtros.',
      );
    });

    it('antes de pesquisar não pede nada nem mostra o estado vazio (RC23-09)', async () => {
      const { raiz } = await abrir('/pesquisa');
      http.expectNone((r) => r.url === urlPesquisa);
      expect(raiz.querySelector('[role=status]')).toBeNull();
    });

    it('os filtros e a página ficam no URL e repõem a pesquisa ao abrir (RC23-10)', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      preencher(raiz, 'origem', ' Porto ');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      expect(TestBed.inject(Router).url).toBe('/pesquisa?pagina=1&origem=Porto');

      // Recarregar (ou voltar) com a página 2 no URL repõe o formulário e pede essa página.
      await harness.navigateByUrl('/pesquisa?origem=Porto&pagina=2');
      const pedido = http.expectOne((r) => r.url === urlPesquisa);
      expect(pedido.request.params.get('origem')).toBe('Porto');
      expect(pedido.request.params.get('pagina')).toBe('2');
      pedido.flush({ total: 21, pagina: 2, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(raiz.querySelector<HTMLInputElement>('#origem')?.value).toBe('Porto');
      expect(raiz.textContent).toContain('Página 2');
    });

    it('depois de «Seguinte» o foco vai para o título (RC23-10)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 21, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      const seguinte = [...raiz.querySelectorAll<HTMLButtonElement>('nav button')].find((b) =>
        b.textContent?.includes('Seguinte'),
      )!;
      seguinte.click();
      await harness.fixture.whenStable();
      const pedido = http.expectOne((r) => r.url === urlPesquisa);
      expect(pedido.request.params.get('pagina')).toBe('2');
      pedido.flush({ total: 21, pagina: 2, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(document.activeElement?.id).toBe('titulo-pesquisa');
      expect(TestBed.inject(Router).url).toBe('/pesquisa?pagina=2');
    });

    it('mudar o URL antes da resposta cancela o pedido anterior (RV66-01)', async () => {
      const { harness } = await abrir('/pesquisa?pagina=2');
      const antigo = http.expectOne((r) => r.url === urlPesquisa);
      await harness.navigateByUrl('/pesquisa?pagina=1');
      expect(antigo.cancelled).toBeTrue();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 21, pagina: 1, tamanho: 20, viagens: [encontrada()] });
    });

    it('um «Seguinte» falhado não deixa o foco marcado para a pesquisa seguinte (RV66-02)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 21, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      const seguinte = [...raiz.querySelectorAll<HTMLButtonElement>('nav button')].find((b) =>
        b.textContent?.includes('Seguinte'),
      )!;
      seguinte.click();
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ erro: 'Falhou.' }, { status: 500, statusText: 'Erro' });
      (document.activeElement as HTMLElement | null)?.blur();
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 21, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(document.activeElement?.id).not.toBe('titulo-pesquisa');
    });

    it('voltar a /pesquisa sem página limpa os resultados e o formulário (RV66-03)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?origem=Porto&pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      await harness.navigateByUrl('/pesquisa');
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(raiz.querySelector('.resultados')).toBeNull();
      expect(raiz.querySelector<HTMLInputElement>('#origem')?.value).toBe('');
    });

    it('o detalhe aberto de uma pesquisa volta a ela com os filtros (RC23-10)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?origem=Porto&pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      raiz.querySelector<HTMLAnchorElement>(`.resultados a[href="/pesquisa/${id}"]`)!.click();
      await harness.fixture.whenStable();
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(rota());
      harness.detectChanges();
      const voltar = harness.routeNativeElement!.querySelector('a');
      expect(voltar?.textContent).toContain('Voltar à pesquisa');
      expect(voltar?.getAttribute('href')).toBe('/pesquisa?pagina=1&origem=Porto');
    });

    it('com 1 lugar escreve «1 lugar disponível» (RC23-22)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({
          total: 1,
          pagina: 1,
          tamanho: 20,
          viagens: [{ ...encontrada(), lugaresDisponiveis: 1 }],
        });
      harness.detectChanges();
      expect(raiz.textContent).toContain('1 lugar disponível');
      expect(raiz.textContent).not.toContain('1 lugares');
    });

    it('agrupa os resultados por dia, com o cabeçalho por extenso e só a hora em cada linha (desenho A)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({
          total: 3,
          pagina: 1,
          tamanho: 20,
          viagens: [
            { ...encontrada(), id: 'v1', partidaEm: '2030-12-02T07:40:00Z' },
            { ...encontrada(), id: 'v2', partidaEm: '2030-12-02T18:05:00Z' },
            { ...encontrada(), id: 'v3', partidaEm: '2030-12-03T08:00:00Z' },
          ],
        });
      harness.detectChanges();
      const dias = [...raiz.querySelectorAll('.resultados h2')].map(texto);
      expect(dias).toEqual(['Segunda-feira, 2 de dezembro', 'Terça-feira, 3 de dezembro']);
      const listas = raiz.querySelectorAll('.resultados ul');
      expect(listas.length).toBe(2);
      expect([...listas[0].querySelectorAll('.hora')].map(texto)).toEqual(['07:40', '18:05']);
      expect([...listas[1].querySelectorAll('.hora')].map(texto)).toEqual(['08:00']);
      // A data já está no cabeçalho do dia: cada linha não a repete.
      expect(raiz.textContent).not.toContain('2030');
    });

    it('junto ao total diz que as horas são de Portugal continental (RNF-FIA-04)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ total: 1, pagina: 1, tamanho: 20, viagens: [encontrada()] });
      harness.detectChanges();
      expect(texto(raiz.querySelector('.resumo'))).toBe(
        '1 viagem encontrada Hora de Portugal continental',
      );
    });

    it('a ligação ao detalhe diz a hora, a origem e o destino, e o perfil fica fora dela (RF-F003-03/04)', async () => {
      const { harness, raiz } = await abrir('/pesquisa?pagina=1');
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({
          total: 1,
          pagina: 1,
          tamanho: 20,
          viagens: [{ ...encontrada(), partidaEm: '2030-12-02T07:40:00Z', pontosAdicionais: 3 }],
        });
      harness.detectChanges();
      const detalhe = raiz.querySelector<HTMLAnchorElement>(
        `.resultados a[href="/pesquisa/${id}"]`,
      )!;
      // O leitor de ecrã ouve a origem e o destino; os nós da linha são só decorativos.
      expect(texto(detalhe)).toBe('07:40 Origem: Porto, destino: Felgueiras');
      expect(detalhe.querySelector('.linha-nos')?.getAttribute('aria-hidden')).toBe('true');
      // A área de clique da ligação cobre a linha toda (pseudo-elemento absoluto)...
      expect(getComputedStyle(detalhe, '::after').position).toBe('absolute');
      // ... mas a ligação ao perfil não está dentro dela e fica por cima, clicável e focável.
      const perfil = raiz.querySelector<HTMLAnchorElement>(
        '.resultados a[href="/utilizadores/condutor-1"]',
      )!;
      expect(detalhe.contains(perfil)).toBeFalse();
      expect(getComputedStyle(perfil).zIndex).toBe('1');
      expect(perfil.tabIndex).toBe(0);
      const linha = texto(raiz.querySelector('.resultados li'));
      expect(linha).toContain('Condutor: Ana Silva · Classificação 4,5');
      expect(linha).toContain('52,4 km · cerca de 1 h 15 min');
      expect(linha).toContain('2 lugares disponíveis');
      expect(linha).toContain('3 pontos adicionais');
    });

    it('mostra o erro { erro } devolvido pela API', async () => {
      const { harness, raiz } = await abrir('/pesquisa');
      raiz.querySelector('form')!.dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      http
        .expectOne((r) => r.url === urlPesquisa)
        .flush({ erro: 'Paginação inválida.' }, { status: 400, statusText: 'Erro' });
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Paginação inválida.');
    });
  });

  describe('detalhe', () => {
    it('mostra o condutor, os lugares, o custo indicativo e a rota com os pontos', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      expect(raiz.textContent).toContain('A carregar a viagem');
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      harness.detectChanges();
      expect(raiz.textContent).toContain('A carregar a rota');
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(rota());
      semPedidoDePassageiros();
      harness.detectChanges();

      expect(raiz.textContent).toContain('2 lugares disponíveis');
      expect(raiz.textContent).toContain('1 ponto adicional');
      expect(raiz.textContent).toContain('Ana Silva');
      expect(raiz.textContent).toContain('Custo indicativo');
      // RC23-05: o custo em português de Portugal, como na gestão (o espaço antes do € é especial).
      const texto = raiz.textContent!.replace(/\s/g, ' ');
      expect(texto).toContain('5,00 € por participante');
      expect(texto).toContain('total 10,00 €');
      expect(raiz.textContent).toContain('não é um preço');
      expect(raiz.textContent).toContain('A linha do mapa é aproximada');
      // A lista dos pontos (desenho A): o local em destaque e o tipo por baixo.
      const lista = raiz.querySelector('app-pontos-rota')!;
      const locais = [...lista.querySelectorAll('.ponto-local')].map((e) => e.textContent);
      const tipos = [...lista.querySelectorAll('.ponto-tipo')].map((e) => e.textContent);
      expect(locais).toEqual(['Porto', 'Felgueiras']);
      expect(tipos).toEqual(['Partida', 'Destino']);
    });

    it('comunica a falha do serviço de mapas sem esconder o detalhe', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush({ erro: 'Serviço de mapas indisponível.' }, { status: 503, statusText: 'Erro' });
      semPedidoDePassageiros();
      harness.detectChanges();

      expect(raiz.textContent).toContain('Felgueiras');
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain(
        'A rota está indisponível: Serviço de mapas indisponível.',
      );
      expect(raiz.querySelector('app-mapa')).toBeNull();
    });

    // Desenho A (W3): uma só distância e duração (decisão 7 de 30/11).
    it('mostra uma só distância e duração: a da rota quando existe (W3)', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      harness.detectChanges();
      // Enquanto a rota carrega, não se mostra a distância da viagem, que ia mudar logo a seguir.
      expect(texto(raiz.querySelector('.factos'))).not.toContain('52,4 km');
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush({ ...rota(), distanciaTotalKm: 60.5, duracaoTotalMinutos: 58 });
      semPedidoDePassageiros();
      harness.detectChanges();
      const factos = texto(raiz.querySelector('.factos'));
      expect(factos).toContain('60,5 km');
      expect(factos).toContain('58 min');
      expect(factos).toContain('5,00 €');
      expect(factos).toContain('por participante');
      expect(raiz.textContent).not.toContain('52,4 km');
    });

    it('sem rota mostra a distância e a duração da viagem (W3)', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush(RESPOSTAS_API.mapasIndisponiveis, { status: 503, statusText: 'Erro' });
      semPedidoDePassageiros();
      harness.detectChanges();
      const factos = texto(raiz.querySelector('.factos'));
      expect(factos).toContain('52,4 km');
      expect(factos).toContain('1 h 15 min');
    });

    it('sem distância na viagem nem rota diz «Distância e duração indisponíveis.» (W3)', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush({
        ...detalhe(),
        distanciaKm: null,
        duracaoMinutos: null,
        estimativaCusto: null,
        estimativaIndisponivelMotivo: 'A distância da viagem ainda não foi calculada.',
      });
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush(RESPOSTAS_API.mapasIndisponiveis, { status: 503, statusText: 'Erro' });
      semPedidoDePassageiros();
      harness.detectChanges();
      // Sem estimativa, os factos não têm o custo e o motivo aparece por baixo deles.
      expect(texto(raiz.querySelector('.factos'))).toBe('Distância e duração indisponíveis.');
      expect(texto(raiz.querySelector('.detalhe-cabeca'))).toContain(
        'Custo indicativo: A distância da viagem ainda não foi calculada.',
      );
    });

    it('sem mapas mostra a origem e o destino em linha por cima da caixa de erro (W3, 8d)', async () => {
      const { harness, raiz } = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush(RESPOSTAS_API.mapasIndisponiveis, { status: 503, statusText: 'Erro' });
      semPedidoDePassageiros();
      harness.detectChanges();
      const lista = raiz.querySelector('app-pontos-rota')!;
      const locais = [...lista.querySelectorAll('.ponto-local')].map((e) => e.textContent);
      expect(locais).toEqual(['Porto', 'Felgueiras']);
      const erro = raiz.querySelector('.notice.error[role=alert]');
      expect(erro?.textContent).toContain('A rota está indisponível');
      const botao = [...raiz.querySelectorAll('button')].find((b) =>
        b.textContent?.includes('Tentar carregar a rota'),
      );
      emOrdem(lista, erro, botao ?? null);
    });

    it('o estado do pedido aparece numa faixa: aceite a lima, pendente tracejada (W3)', async () => {
      const aceite = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      aceite.harness.detectChanges();
      const faixa = aceite.raiz.querySelector('.faixa');
      expect(faixa?.classList).toContain('faixa-aceite');
      expect(texto(faixa)).toBe('O teu pedido nesta viagem está aceite.');
    });

    it('com o pedido pendente a faixa é a tracejada; sem pedido não há faixa (W3)', async () => {
      const pendente = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pp', estado: 'Pendente' },
      });
      semPedidoDePassageiros();
      pendente.harness.detectChanges();
      expect(pendente.raiz.querySelector('.faixa')?.classList).toContain('faixa-pendente');
      // Sem pedido (o detalhe é relido pelo tempo real), a faixa desaparece.
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(rota());
      pendente.harness.detectChanges();
      expect(pendente.raiz.querySelector('.faixa')).toBeNull();
    });

    it('«Contactar condutor» é a ação principal e «Avisos da viagem» a secundária (W3)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      // Continuam a ser ligações (navegam), com o aspeto de botões.
      const contactar = raiz.querySelector('a.button.primary');
      expect(texto(contactar)).toBe('Contactar condutor');
      expect(contactar?.getAttribute('href')).toContain('/mensagens');
      const avisos = raiz.querySelector(`a.button[href="/avisos/${id}"]`);
      expect(texto(avisos)).toBe('Avisos da viagem');
      expect(avisos?.classList).not.toContain('primary');
    });

    it('a ordem na página é cabeçalho, estado do pedido, mapa, pontos e o resto (W3, decisão 9)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      const passageiros = [...raiz.querySelectorAll('h2')].find((h) =>
        h.textContent?.includes('Passageiros aceites'),
      );
      emOrdem(
        raiz.querySelector('h1'),
        raiz.querySelector('.factos'),
        raiz.querySelector('.faixa'),
        raiz.querySelector('app-mapa'),
        raiz.querySelector('app-pontos-rota'),
        passageiros ?? null,
        raiz.querySelector('a.button.primary'),
      );
    });

    /** Abre o detalhe com a rota já respondida; o pedido dos passageiros fica por responder. */
    async function abrirDetalhe(viagem = detalhe()) {
      const aberto = await abrir(`/pesquisa/${id}`);
      http.expectOne(`${base}/viagens/${id}`).flush(viagem);
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(rota());
      return aberto;
    }

    it('recarregar a rota cancela o pedido em fundo por responder (RV66-04)', async () => {
      const { harness } = await abrirDetalhe();
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      const emFundo = http.expectOne(`${base}/rotas/viagens/${id}`);
      (harness.routeDebugElement!.componentInstance as DetalhePage).carregarRota();
      expect(emFundo.cancelled).toBeTrue();
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(rota());
    });

    it('o passageiro aceite vê os nomes e os pontos dos aceites (AT-WEB-F003-07, P-13)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([
        { id: 'pa', passageiroId: 'aluno-1', nome: 'Paula', recolha: 'Paredes', destino: null },
        { id: 'pb', passageiroId: 'p-b', nome: 'Pedro', recolha: null, destino: 'Lousada' },
      ]);
      harness.detectChanges();
      const linhas = [...raiz.querySelectorAll('li')].map((li) => li.textContent ?? '');
      expect(linhas.some((l) => l.includes('Paula') && l.includes('Paredes'))).toBeTrue();
      // Um ponto `null` segue a viagem (P-20): Pedro sai da origem da viagem.
      expect(linhas.some((l) => l.includes('Pedro') && l.includes('Porto'))).toBeTrue();
      expect(raiz.querySelector('a[href="/avisos/' + id + '"]')).not.toBeNull();
      expect(raiz.textContent).toContain('O teu pedido nesta viagem está aceite.');
    });

    it('com o pedido pendente mostra o estado e não pede os passageiros nem mostra os avisos (AT-WEB-F003-08)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pp', estado: 'Pendente' },
      });
      semPedidoDePassageiros();
      harness.detectChanges();
      expect(raiz.textContent).toContain('O teu pedido nesta viagem está pendente.');
      // A ligação diz o que faz (e não «aqui») e leva à página do pedido (WCAG 2.4.4).
      const ligacao = raiz.querySelector(`a[href="/participacoes/${id}"]`);
      expect(ligacao?.textContent).toContain('Cancelar o pedido nesta viagem');
      expect(raiz.textContent).not.toContain('Pedir participação');
      expect(raiz.textContent).not.toContain('Passageiros aceites');
      expect(raiz.querySelector('a[href="/avisos/' + id + '"]')).toBeNull();
      expect(raiz.querySelector('app-mapa')).not.toBeNull();
      expect(TestBed.inject(NotificacaoUiService).mensagem()).toBeNull();
      expect(raiz.textContent).toContain('Contactar condutor');
    });

    it('com o pedido aceite numa viagem que já partiu não oferece cancelar (RF-F004-16)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        partidaEm: '2020-01-01T09:30:00Z',
        estado: 'Concluida',
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.textContent).toContain('O teu pedido nesta viagem está aceite.');
      expect(raiz.textContent).not.toContain('Cancelar o pedido nesta viagem');
      expect(raiz.querySelector(`a[href="/participacoes/${id}"]`)).toBeNull();
      expect(raiz.querySelector('a[href="/participacoes"]')?.textContent).toContain(
        'Os meus pedidos',
      );
    });

    it('com o pedido aceite mas sem permissão nos passageiros (cancelado entretanto) esconde a secção sem alerta', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http
        .expectOne(`${base}/viagens/${id}/passageiros`)
        .flush(RESPOSTAS_API.semPermissaoPassageiros, { status: 403, statusText: 'Proibido' });
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('Passageiros aceites');
      expect(raiz.querySelector('[role=alert]')).toBeNull();
      expect(raiz.textContent).toContain('Contactar condutor');
    });

    it('o condutor vê «Gerir pedidos e passageiros» e não «Contactar condutor»', async () => {
      const { harness, raiz } = await abrirDetalhe({ ...detalhe(), condutorId: 'aluno-1' });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.textContent).toContain('Gerir pedidos e passageiros');
      expect(raiz.textContent).not.toContain('Contactar condutor');
      expect(raiz.textContent).toContain('Ainda não há passageiros aceites.');
    });

    it('um aviso do hub volta a pedir a rota e, com o pedido aceite, os passageiros', async () => {
      const { harness, raiz } = await abrirDetalhe();
      semPedidoDePassageiros();
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      http
        .expectOne(`${base}/viagens/${id}`)
        .flush({ ...detalhe(), minhaParticipacao: { id: 'pa', estado: 'Aceite' } });
      const comParagem = rota();
      comParagem.pontosOrdenados.splice(1, 0, {
        ordem: 1,
        tipo: 'Recolha',
        local: 'Paredes',
        latitude: 41.2,
        longitude: -8.33,
      });
      http.expectOne(`${base}/rotas/viagens/${id}`).flush(comParagem);
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.querySelector('app-pontos-rota')?.textContent).toContain('Paredes');
      expect(raiz.textContent).toContain('Ainda não há passageiros aceites.');
    });

    it('um aviso do hub com a rota já à vista atualiza o mapa sem o trocar por «A carregar» (RC26-15)', async () => {
      const { harness, raiz } = await abrirDetalhe();
      semPedidoDePassageiros();
      harness.detectChanges();
      const mapaAntes = raiz.querySelector('app-mapa');
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('A carregar a rota');
      expect(raiz.querySelector('app-mapa')).toBe(mapaAntes);
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      // Uma falha em fundo mantém a rota que se via, sem alerta.
      http
        .expectOne(`${base}/rotas/viagens/${id}`)
        .flush(RESPOSTAS_API.mapasIndisponiveis, { status: 503, statusText: 'Erro' });
      harness.detectChanges();
      expect(raiz.querySelector('app-mapa')).toBe(mapaAntes);
      expect(raiz.querySelector('[role=alert]')).toBeNull();
    });

    it('dois avisos seguidos do hub deixam só um pedido da rota em curso (RC26-15)', async () => {
      const { harness } = await abrirDetalhe();
      semPedidoDePassageiros();
      harness.detectChanges();
      const tempoReal = TestBed.inject(TempoRealService);
      tempoReal.avisarAlteracaoLocal();
      tempoReal.avisarAlteracaoLocal();
      http.match(`${base}/viagens/${id}`).forEach((pedido) => pedido.flush(detalhe()));
      const rotas = http.match(`${base}/rotas/viagens/${id}`);
      expect(rotas.length).toBe(2);
      expect(rotas[0].cancelled).toBeTrue();
      rotas[1].flush(rota());
    });

    it('numa viagem ativa que já partiu não oferece o pedido e diz porquê (RC24-11)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        partidaEm: new Date(Date.now() - 10 * 60_000).toISOString(),
      });
      semPedidoDePassageiros();
      harness.detectChanges();
      expect(raiz.textContent).toContain('Esta viagem já não aceita pedidos: já partiu.');
      expect(raiz.textContent).not.toContain('Pedir participação');
    });

    it('numa viagem cheia não oferece o pedido e diz porquê (RC24-11)', async () => {
      const { harness, raiz } = await abrirDetalhe({ ...detalhe(), lugaresDisponiveis: 0 });
      semPedidoDePassageiros();
      harness.detectChanges();
      expect(raiz.textContent).toContain('Esta viagem não tem lugares disponíveis.');
      expect(raiz.textContent).not.toContain('Pedir participação');
    });

    it('numa viagem concluída, quem participou abre a avaliação no detalhe (RC27-10)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        estado: 'Concluida',
        partidaEm: '2026-11-01T09:00:00Z',
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      const botao = [...raiz.querySelectorAll('button')].find((b) =>
        b.textContent?.includes('Avaliar participantes'),
      )!;
      botao.click();
      harness.detectChanges();
      // O passageiro avalia o condutor (do detalhe) e os outros aceites.
      http.expectOne(`${base}/viagens/${id}`).flush(detalhe());
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.querySelector('app-avaliar-participante')).not.toBeNull();
      expect(raiz.querySelector('select')?.textContent).toContain('Ana Silva');
    });

    it('numa viagem ativa não oferece avaliar no detalhe (RC27-10)', async () => {
      const { harness, raiz } = await abrirDetalhe({
        ...detalhe(),
        minhaParticipacao: { id: 'pa', estado: 'Aceite' },
      });
      http.expectOne(`${base}/viagens/${id}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('Avaliar participantes');
    });

    it('vindo de fora da pesquisa, «Voltar à pesquisa» abre a pesquisa vazia', async () => {
      const { harness, raiz } = await abrirDetalhe();
      semPedidoDePassageiros();
      harness.detectChanges();
      expect(raiz.querySelector('a')?.getAttribute('href')).toBe('/pesquisa');
    });

    it('um identificador mal formado não faz pedidos', async () => {
      const { raiz } = await abrir('/pesquisa/a-b');
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Viagem não encontrada.');
      http.expectNone(`${base}/viagens/a-b`);
    });
  });

  describe('datas da pesquisa (hora de Portugal, RNF-FIA-04)', () => {
    it('formatarDia escreve o dia por extenso, com maiúscula', () => {
      expect(formatarDia('2030-12-02T07:40:00Z')).toBe('Segunda-feira, 2 de dezembro');
      // 23:30 UTC no verão já é o dia seguinte em Portugal (UTC+1).
      expect(formatarDia('2030-07-01T23:30:00Z')).toBe('Terça-feira, 2 de julho');
    });

    it('formatarHora devolve só a hora e os minutos', () => {
      expect(formatarHora('2030-12-02T07:40:00Z')).toBe('07:40');
      expect(formatarHora('2030-07-01T23:30:00Z')).toBe('00:30');
    });
  });

  /**
   * Confirma que não se pediram os passageiros aceites: quem não é o condutor nem tem o pedido
   * aceite (`minhaParticipacao`) receberia 403 (P-13).
   */
  function semPedidoDePassageiros() {
    http.expectNone(`${base}/viagens/${id}/passageiros`);
  }

  /** Confirma que os elementos existem e aparecem na página por esta ordem (ordem de leitura). */
  function emOrdem(...elementos: (Element | null)[]) {
    elementos.forEach((elemento) => expect(elemento).not.toBeNull());
    for (let i = 1; i < elementos.length; i++) {
      const posicao = elementos[i - 1]!.compareDocumentPosition(elementos[i]!);
      expect(posicao & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
  }

  /** Texto de um elemento com os espaços seguidos reduzidos a um (o modelo tem mudanças de linha). */
  function texto(elemento: Element | null): string {
    return (elemento?.textContent ?? '').replace(/\s+/g, ' ').trim();
  }
});
