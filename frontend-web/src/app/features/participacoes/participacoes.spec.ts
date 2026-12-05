import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { SessaoService } from '../../core/sessao.service';
import { formatarHora, formatarPartida } from '../../shared/datas';
import { ImpactoSimulado, SimulacaoPedido } from '../../shared/models/participacao';
import { RotaDaViagem } from '../../shared/models/rota';
import { DetalhesViagem } from '../../shared/models/viagem';
import { RESPOSTAS_API } from '../../../testing/respostas-api';
import { TempoRealService } from '../../core/tempo-real.service';
import { SIMULACAO_FALHOU } from './gerir-pedidos.component';
import { SEM_PONTOS } from './pedir-participacao.component';
import { descricaoDoFoco } from '../../../testing/acessibilidade';

/**
 * Alinhamento da página de participações (I073) ao contrato da I112: simulação do passageiro
 * em `simular-pedido`, corpo dos pedidos só com os campos do contrato, histórico paginado e
 * simulação do condutor com a rota no mapa.
 */
describe('Participações alinhadas ao contrato da I112', () => {
  const base = 'http://localhost:5100/api/v1';
  const viagemId = '22222222-2222-4222-8222-222222222222';
  const futuro = new Date(Date.now() + 7 * 24 * 3600 * 1000).toISOString();
  let http: HttpTestingController;

  const detalhe = (condutorId = 'condutor-1'): DetalhesViagem => ({
    id: viagemId,
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: futuro,
    lugaresDisponiveis: 2,
    lugaresOferecidos: 3,
    distanciaKm: 52.4,
    duracaoMinutos: 75,
    pontosAdicionais: 0,
    condutor: { id: condutorId, nome: 'Ana Silva', classificacaoMedia: null },
    estado: 'Ativa',
    condutorId,
    estimativaCusto: null,
    estimativaIndisponivelMotivo: 'Sem estimativa.',
    minhaParticipacao: null,
  });
  /** Detalhe visto por um passageiro com o pedido no estado indicado (`minhaParticipacao`). */
  const comPedido = (estado: 'Pendente' | 'Aceite'): DetalhesViagem => ({
    ...detalhe(),
    minhaParticipacao: { id: 'pedido-8', estado },
  });
  const rota = (): RotaDaViagem => ({
    pontosOrdenados: [
      { ordem: 0, tipo: 'Origem', local: 'Porto', latitude: 41.15, longitude: -8.61 },
      { ordem: 1, tipo: 'Recolha', local: 'Maia', latitude: 41.23, longitude: -8.62 },
      { ordem: 2, tipo: 'DestinoViagem', local: 'Felgueiras', latitude: 41.36, longitude: -8.2 },
    ],
    distanciaTotalKm: 60,
    duracaoTotalMinutos: 85,
    geometria: [
      [41.15, -8.61],
      [41.36, -8.2],
    ],
    geometriaAproximada: false,
  });
  const impacto = (): ImpactoSimulado => ({
    distanciaOriginalKm: 52.4,
    duracaoOriginalMinutos: 75,
    distanciaSimuladaKm: 60,
    duracaoSimuladaMinutos: 85,
    desvioDistanciaKm: 7.6,
    desvioDuracaoMinutos: 10,
    rotaSimulada: rota(),
  });
  const historicoVazio = (total = 0) => ({
    pagina: 1,
    tamanho: 20,
    totais: { pedidosEfetuados: total },
    pedidosEfetuados: [],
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
    spyOn(window, 'confirm').and.returnValue(true);
  });

  afterEach(() => {
    // O tempo real pede um bilhete do hub; não interessa a estes testes.
    http.match(base + '/autenticacao/bilhete-hub');
    http.verify();
    TestBed.inject(SessaoService).terminar();
  });

  /**
   * Abre a página. Em `/participacoes` responde ao histórico (1.ª página dos meus pedidos); em
   * `/participacoes/:id` responde ao detalhe da viagem.
   */
  async function abrir(url: string, viagem: DetalhesViagem | null, totalPedidos = 0) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    harness.detectChanges();
    if (viagem) {
      http.expectOne(base + '/viagens/' + viagemId).flush(viagem);
    } else {
      const historico = http.expectOne((r) => r.url === base + '/historico');
      expect(historico.request.params.get('pagina')).toBe('1');
      expect(historico.request.params.get('tamanho')).toBe('20');
      historico.flush(historicoVazio(totalPedidos));
    }
    harness.detectChanges();
    await harness.fixture.whenStable();
    return { harness, raiz: harness.routeNativeElement as HTMLElement };
  }

  function botao(raiz: HTMLElement, texto: string) {
    const encontrado = [...raiz.querySelectorAll('button')].find((b) =>
      b.textContent?.includes(texto),
    );
    if (!encontrado) throw new Error(`Botão «${texto}» não encontrado`);
    return encontrado;
  }

  function escrever(raiz: HTMLElement, nome: string, valor: string) {
    const campo = raiz.querySelector<HTMLInputElement>(`input[name="${nome}"]`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
  }

  it('o passageiro simula o pedido em simular-pedido, só com recolha e destino, e vê o impacto', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    escrever(raiz, 'recolha', ' Maia ');
    harness.detectChanges();
    botao(raiz, 'Simular impacto').click();

    const pedido = http.expectOne(base + `/viagens/${viagemId}/simular-pedido`);
    expect(pedido.request.method).toBe('POST');
    expect(pedido.request.body).toEqual({ recolha: 'Maia', destino: null });
    pedido.flush(impacto());
    harness.detectChanges();

    expect(raiz.textContent).toContain('Impacto do teu pedido');
    expect(raiz.textContent).toContain('Diferença: 7,6 km, 10 min.');
    const pontos = raiz.querySelector('app-pontos-rota')?.textContent;
    expect(pontos).toContain('Maia');
    expect(pontos).toContain('Recolha de passageiro');
  });

  it('quem já tem um pedido pendente nesta viagem não vê o formulário (sem ler o histórico)', async () => {
    // O pedido vem no detalhe; o afterEach (http.verify) confirma que /historico não foi pedido.
    const { raiz } = await abrir('/participacoes/' + viagemId, comPedido('Pendente'));
    expect(raiz.querySelector('input[name="recolha"]')).toBeNull();
    expect(raiz.textContent).toContain('Já tens um pedido pendente nesta viagem.');
    expect(raiz.querySelector('a[href="/participacoes"]')).not.toBeNull();
  });

  it('quem tem um pedido ativo cancela-o na viagem, com confirmação, e o formulário volta', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, comPedido('Aceite'));
    botao(raiz, 'Cancelar pedido').click();
    expect(window.confirm).toHaveBeenCalledWith(
      'Confirmas que pretendes cancelar o teu pedido nesta viagem?',
    );
    const pedido = http.expectOne(base + '/participacoes/pedido-8/cancelar');
    expect(pedido.request.method).toBe('POST');
    expect(pedido.request.body).toBeNull();
    pedido.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne(base + '/viagens/' + viagemId).flush(detalhe());
    harness.detectChanges();
    expect(raiz.textContent).toContain('Pedido cancelado.');
    expect(raiz.querySelector('input[name="recolha"]')).not.toBeNull();
  });

  it('depois de cancelar, e antes de a viagem ser relida, o botão já não existe (sem segundo cancelamento)', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, comPedido('Aceite'));
    botao(raiz, 'Cancelar pedido').click();
    http
      .expectOne(base + '/participacoes/pedido-8/cancelar')
      .flush(null, { status: 204, statusText: 'No Content' });
    harness.detectChanges();
    // O detalhe ainda não chegou: o pedido continua no ecrã, mas já não se pode cancelar de novo.
    expect(
      [...raiz.querySelectorAll('button')].some((b) => b.textContent?.includes('Cancelar')),
    ).toBeFalse();
    expect(raiz.textContent).not.toContain('já não se pode cancelar');
    http.expectOne(base + '/viagens/' + viagemId).flush(detalhe());
  });

  it('o 409 do cancelamento mostra o texto da API, sem «Pedido cancelado.» e com o botão de novo disponível', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, comPedido('Aceite'));
    botao(raiz, 'Cancelar pedido').click();
    http
      .expectOne(base + '/participacoes/pedido-8/cancelar')
      .flush(RESPOSTAS_API.naoCancelavel, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
      RESPOSTAS_API.naoCancelavel.erro,
    );
    expect(raiz.textContent).not.toContain('Pedido cancelado.');
    // A viagem não é relida (o afterEach confirma) e o botão volta a poder ser usado.
    expect(botao(raiz, 'Cancelar pedido').disabled).toBeFalse();
  });

  it('um pedido aceite de uma viagem que já partiu não tem botão de cancelar (RF-F004-16)', async () => {
    const partida = new Date(Date.now() - 3600 * 1000).toISOString();
    const { raiz } = await abrir('/participacoes/' + viagemId, {
      ...comPedido('Aceite'),
      partidaEm: partida,
    });
    expect(raiz.textContent).toContain('já não se pode cancelar');
    expect(
      [...raiz.querySelectorAll('button')].some((b) => b.textContent?.includes('Cancelar')),
    ).toBeFalse();
  });

  it('um pedido pendente cancela-se mesmo depois da hora de partida', async () => {
    const partida = new Date(Date.now() - 3600 * 1000).toISOString();
    const { raiz } = await abrir('/participacoes/' + viagemId, {
      ...comPedido('Pendente'),
      partidaEm: partida,
    });
    expect(botao(raiz, 'Cancelar pedido')).toBeTruthy();
  });

  it('sem confirmação o pedido ativo não é cancelado', async () => {
    (window.confirm as jasmine.Spy).and.returnValue(false);
    const { raiz } = await abrir('/participacoes/' + viagemId, comPedido('Pendente'));
    botao(raiz, 'Cancelar pedido').click();
    http.expectNone(base + '/participacoes/pedido-8/cancelar');
  });

  it('a rejeição avisada pelo hub volta a mostrar o formulário', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, comPedido('Pendente'));
    expect(raiz.querySelector('input[name="recolha"]')).toBeNull();

    // O condutor rejeita: o hub avisa e a página relê o detalhe, já sem pedido ativo.
    TestBed.inject(TempoRealService).avisarAlteracaoLocal();
    http.expectOne(base + '/viagens/' + viagemId).flush(detalhe());
    harness.detectChanges();
    expect(raiz.querySelector('input[name="recolha"]')).not.toBeNull();
    expect(raiz.textContent).not.toContain('Já tens um pedido');
  });

  it('sem pedido ativo (nenhum, rejeitado ou cancelado: minhaParticipacao a null) vê o formulário', async () => {
    const { raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    expect(raiz.querySelector('input[name="recolha"]')).not.toBeNull();
  });

  it('sem nenhum ponto, simular ou pedir diz o que falta junto dos campos e foca a recolha (P-20, RC24-18)', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    expect(botao(raiz, 'Simular impacto').disabled).toBeFalse();
    expect(botao(raiz, 'Enviar pedido').disabled).toBeFalse();
    botao(raiz, 'Enviar pedido').click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(raiz.querySelector('#erro-pontos')?.textContent).toContain(SEM_PONTOS);
    expect(document.activeElement?.id).toBe('recolha');
    expect(descricaoDoFoco()).toContain(SEM_PONTOS);
    botao(raiz, 'Simular impacto').click();
    // Nenhum pedido à API (o afterEach confirma). Escrever um ponto apaga o erro.
    escrever(raiz, 'recolha', 'Maia');
    harness.detectChanges();
    expect(raiz.querySelector('#erro-pontos')).toBeNull();
  });

  it('o erro da API sobre os pontos aparece junto dos campos e o foco vai para o campo preenchido (RC24-18)', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    expect(raiz.querySelector<HTMLInputElement>('#recolha')?.autocomplete).toBe('off');
    escrever(raiz, 'destino', 'Lugar inexistente');
    harness.detectChanges();
    botao(raiz, 'Enviar pedido').click();
    http
      .expectOne(base + '/pedidos')
      .flush({ erro: 'Local não encontrado.' }, { status: 422, statusText: 'Erro' });
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(document.activeElement?.id).toBe('destino-pedido');
    expect(descricaoDoFoco()).toContain('Local não encontrado.');
    expect(raiz.querySelector('form [role="alert"]')?.textContent).toContain(
      'Local não encontrado.',
    );
  });

  it('um erro que não é dos pontos não mexe no foco nem descreve os campos (RV66-08)', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    escrever(raiz, 'recolha', 'Maia');
    harness.detectChanges();
    (document.activeElement as HTMLElement | null)?.blur();
    botao(raiz, 'Enviar pedido').click();
    http
      .expectOne(base + '/pedidos')
      .flush({ erro: 'A viagem já partiu.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(raiz.querySelector('form [role="alert"]')?.textContent).toContain('A viagem já partiu.');
    expect(raiz.querySelector('#erro-pontos')).toBeNull();
    expect(document.activeElement?.id).not.toBe('recolha');
  });

  it('mudar um ponto depois de simular apaga a simulação (RC24-20)', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    escrever(raiz, 'recolha', 'Maia');
    harness.detectChanges();
    botao(raiz, 'Simular impacto').click();
    http.expectOne(base + `/viagens/${viagemId}/simular-pedido`).flush(impacto());
    harness.detectChanges();
    expect(raiz.textContent).toContain('Impacto do teu pedido');
    escrever(raiz, 'recolha', 'Ermesinde');
    harness.detectChanges();
    expect(raiz.textContent).not.toContain('Impacto do teu pedido');
    expect(raiz.querySelector('app-mapa')).toBeNull();
  });

  it('numa viagem ativa que já partiu não há formulário e diz-se porquê (RC24-11)', async () => {
    const { raiz } = await abrir('/participacoes/' + viagemId, {
      ...detalhe(),
      partidaEm: new Date(Date.now() - 10 * 60_000).toISOString(),
    });
    expect(raiz.querySelector('form')).toBeNull();
    expect(raiz.textContent).toContain('Esta viagem já não aceita pedidos: já partiu.');
  });

  it('numa viagem concluída não há formulário e diz-se porquê (RC24-11)', async () => {
    const { raiz } = await abrir('/participacoes/' + viagemId, {
      ...detalhe(),
      estado: 'Concluida',
    });
    expect(raiz.querySelector('form')).toBeNull();
    expect(raiz.textContent).toContain('Esta viagem já não aceita pedidos: não está ativa.');
  });

  it('com 1 lugar escreve «1 lugar disponível» (RC23-22)', async () => {
    const { raiz } = await abrir('/participacoes/' + viagemId, {
      ...detalhe(),
      lugaresDisponiveis: 1,
    });
    expect(raiz.textContent).toContain('1 lugar disponível');
  });

  it('o pedido envia só viagemId, recolha e destino e recarrega a página', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    escrever(raiz, 'destino', 'Lousada');
    harness.detectChanges();
    botao(raiz, 'Enviar pedido').click();

    const pedido = http.expectOne(base + '/pedidos');
    expect(pedido.request.body).toEqual({ viagemId, recolha: null, destino: 'Lousada' });
    pedido.flush({});
    http.expectOne(base + '/viagens/' + viagemId).flush(comPedido('Pendente'));
    harness.detectChanges();
    expect(raiz.textContent).toContain('Pedido enviado.');
    expect(raiz.textContent).toContain('Já tens um pedido pendente nesta viagem.');
  });

  it('o condutor simula o pedido, vê a rota simulada e só então pode aceitar', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe('aluno-1'));
    http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([
      {
        id: 'pedido-1',
        passageiroId: 'p-1',
        nome: 'Rui',
        recolha: 'Maia',
        destino: null,
        criadoEm: futuro,
      },
    ]);
    http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
    harness.detectChanges();
    expect(botao(raiz, 'Aceitar após simulação').disabled).toBeTrue();

    botao(raiz, 'Simular rota').click();
    const simulacao = http.expectOne(base + `/viagens/${viagemId}/simulacao`);
    expect(simulacao.request.body).toEqual({ pedidoId: 'pedido-1' });
    const resposta: SimulacaoPedido = {
      ...impacto(),
      pedidoId: 'pedido-1',
      ordemOriginal: ['Porto', 'Felgueiras'],
      ordemSimulada: ['Porto', 'Maia', 'Felgueiras'],
    };
    simulacao.flush(resposta);
    harness.detectChanges();
    expect(raiz.textContent!.replace(/\s+/g, ' ')).toContain(
      'Ordem com o pedido: Porto → Maia → Felgueiras',
    );
    expect(raiz.querySelector('app-mapa')).not.toBeNull();
    expect(raiz.querySelector('app-pontos-rota')?.textContent).toContain('Maia');

    botao(raiz, 'Aceitar após simulação').click();
    const aceitar = http.expectOne(base + '/participacoes/pedido-1/aceitar');
    expect(aceitar.request.body).toBeNull();
    aceitar.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([]);
    http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
    http.expectOne(base + '/viagens/' + viagemId).flush(detalhe('aluno-1'));
  });

  it('os meus pedidos são paginados pelos totais do histórico', async () => {
    const { harness, raiz } = await abrir('/participacoes', null, 45);
    expect(raiz.textContent).toContain('Página 1 de 3');
    botao(raiz, 'Seguinte').click();
    const segunda = http.expectOne((r) => r.url === base + '/historico');
    expect(segunda.request.params.get('pagina')).toBe('2');
    segunda.flush({ ...historicoVazio(45), pagina: 2 });
    harness.detectChanges();
    expect(raiz.textContent).toContain('Página 2 de 3');
  });

  describe('gestão pelo condutor', () => {
    const pendente = {
      id: 'pedido-1',
      passageiroId: 'p-1',
      nome: 'Rui',
      recolha: 'Maia',
      destino: null,
      criadoEm: futuro,
    };
    const simulacaoDoPedido = (): SimulacaoPedido => ({
      ...impacto(),
      pedidoId: 'pedido-1',
      ordemOriginal: ['Porto', 'Felgueiras'],
      ordemSimulada: ['Porto', 'Maia', 'Felgueiras'],
    });

    /** Abre a gestão como condutor e responde às duas listas. */
    async function abrirGestao() {
      const aberto = await abrir('/participacoes/' + viagemId, detalhe('aluno-1'));
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([pendente]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      aberto.harness.detectChanges();
      return aberto;
    }

    it('o condutor não vê o formulário do pedido', async () => {
      const { raiz } = await abrirGestao();
      expect(raiz.querySelector('input[name="recolha"]')).toBeNull();
    });

    it('rejeitar pede confirmação com o nome e envia sem corpo', async () => {
      const { raiz } = await abrirGestao();
      botao(raiz, 'Rejeitar').click();
      expect(window.confirm).toHaveBeenCalledWith(
        'Confirmas que pretendes rejeitar o pedido de Rui?',
      );
      const pedido = http.expectOne(base + '/participacoes/pedido-1/rejeitar');
      expect(pedido.request.body).toBeNull();
      pedido.flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      http.expectOne(base + '/viagens/' + viagemId).flush(detalhe('aluno-1'));
    });

    it('sem confirmação não envia nada', async () => {
      (window.confirm as jasmine.Spy).and.returnValue(false);
      const { raiz } = await abrirGestao();
      botao(raiz, 'Rejeitar').click();
      http.expectNone(base + '/participacoes/pedido-1/rejeitar');
    });

    it('um aviso do hub não apaga a simulação do pedido ainda pendente', async () => {
      const { harness, raiz } = await abrirGestao();
      botao(raiz, 'Simular rota').click();
      http.expectOne(base + `/viagens/${viagemId}/simulacao`).flush(simulacaoDoPedido());
      harness.detectChanges();
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      // A página também volta a pedir a viagem (lugares) em fundo.
      http.expectOne(base + '/viagens/' + viagemId).flush(detalhe('aluno-1'));
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([pendente]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.textContent).toContain('Simulação antes da decisão');
      expect(botao(raiz, 'Aceitar após simulação').disabled).toBeFalse();
    });

    it('a simulação sai quando o pedido simulado já não está pendente', async () => {
      const { harness, raiz } = await abrirGestao();
      botao(raiz, 'Simular rota').click();
      http.expectOne(base + `/viagens/${viagemId}/simulacao`).flush(simulacaoDoPedido());
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      // A página também volta a pedir a viagem (lugares) em fundo.
      http.expectOne(base + '/viagens/' + viagemId).flush(detalhe('aluno-1'));
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('Simulação antes da decisão');
    });

    it('viagem cheia: o 409 da simulação aparece tal como vem, sem «podes decidir na mesma», e as listas são relidas (RC24-14)', async () => {
      const { harness, raiz } = await abrirGestao();
      botao(raiz, 'Simular rota').click();
      http
        .expectOne(base + `/viagens/${viagemId}/simulacao`)
        .flush(RESPOSTAS_API.semLugares, { status: 409, statusText: 'Conflict' });
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([pendente]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
        RESPOSTAS_API.semLugares.erro,
      );
      expect(raiz.textContent).not.toContain(SIMULACAO_FALHOU);
      expect(botao(raiz, 'Aceitar após simulação').disabled).toBeTrue();
    });

    it('o 409 ao aceitar mostra o texto da API e relê as listas: o pedido cancelado sai (RC24-14, RC24-20)', async () => {
      const { harness, raiz } = await abrirGestao();
      botao(raiz, 'Simular rota').click();
      http.expectOne(base + `/viagens/${viagemId}/simulacao`).flush(simulacaoDoPedido());
      harness.detectChanges();
      botao(raiz, 'Aceitar após simulação').click();
      http
        .expectOne(base + '/participacoes/pedido-1/aceitar')
        .flush({ erro: 'O pedido já foi cancelado.' }, { status: 409, statusText: 'Conflict' });
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      harness.detectChanges();
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
        'O pedido já foi cancelado.',
      );
      expect(raiz.textContent).toContain('Não existem pedidos pendentes.');
    });

    it('o pedido pendente mostra a data e liga ao perfil; os nomes acessíveis começam pelo texto visível (RC24-09, RC24-12, RC24-13)', async () => {
      const { raiz } = await abrirGestao();
      const cartao = raiz.querySelector('article.card')!;
      expect(cartao.querySelector('a[href="/utilizadores/p-1"]')?.textContent).toBe('Rui');
      expect(cartao.textContent).toContain('pedido em');
      expect(cartao.querySelector('span[aria-hidden="true"]')?.textContent).toBe('→');
      for (const texto of ['Simular rota', 'Aceitar após simulação', 'Rejeitar']) {
        expect(botao(raiz, texto).getAttribute('aria-label')).toMatch(new RegExp('^' + texto));
      }
    });

    it('mapas em baixo: a simulação falha, aparece o aviso e o condutor aceita na mesma', async () => {
      const { harness, raiz } = await abrirGestao();
      botao(raiz, 'Simular rota').click();
      http
        .expectOne(base + `/viagens/${viagemId}/simulacao`)
        .flush(RESPOSTAS_API.mapasIndisponiveis, { status: 502, statusText: 'Bad Gateway' });
      harness.detectChanges();
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
        RESPOSTAS_API.mapasIndisponiveis.erro,
      );
      expect(raiz.querySelector('[role="status"]')?.textContent).toContain(SIMULACAO_FALHOU);
      expect(raiz.textContent).not.toContain('Simulação antes da decisão');
      expect(botao(raiz, 'Aceitar após simulação').disabled).toBeFalse();

      botao(raiz, 'Aceitar após simulação').click();
      http
        .expectOne(base + '/participacoes/pedido-1/aceitar')
        .flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne(base + `/viagens/${viagemId}/pedidos`).flush([]);
      http.expectOne(base + `/viagens/${viagemId}/passageiros`).flush([]);
      http.expectOne(base + '/viagens/' + viagemId).flush(detalhe('aluno-1'));
      harness.detectChanges();
      expect(raiz.querySelector('[role="status"]')).toBeNull();
    });
  });

  describe('os meus pedidos', () => {
    const efetuado = {
      id: 'pedido-9',
      viagemId,
      origem: 'Porto',
      destino: 'Felgueiras',
      partidaEm: futuro,
      criadoEm: futuro,
      estado: 'Pendente',
      pontoRecolha: 'Maia',
      pontoDestino: null,
    };

    const passado = new Date(Date.now() - 24 * 3600 * 1000).toISOString();

    /** Abre `/participacoes` com um pedido (pendente e futuro, salvo indicação em `mudancas`). */
    async function abrirComPedido(mudancas: Partial<typeof efetuado> = {}) {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/participacoes');
      harness.detectChanges();
      http
        .expectOne((r) => r.url === base + '/historico')
        .flush({ ...historicoVazio(1), pedidosEfetuados: [{ ...efetuado, ...mudancas }] });
      harness.detectChanges();
      return { harness, raiz: harness.routeNativeElement as HTMLElement };
    }

    it('cancelar um pedido pendente envia sem corpo, volta a pedir a lista e confirma (RC24-10)', async () => {
      const { harness, raiz } = await abrirComPedido();
      botao(raiz, 'Cancelar pedido').click();
      const pedido = http.expectOne(base + '/participacoes/pedido-9/cancelar');
      expect(pedido.request.method).toBe('POST');
      expect(pedido.request.body).toBeNull();
      pedido.flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne((r) => r.url === base + '/historico').flush(historicoVazio());
      harness.detectChanges();
      expect(raiz.querySelector('[role="status"]')?.textContent).toContain('Pedido cancelado.');
    });

    it('cada pedido mostra os pontos indicados; o em branco segue a viagem (RC24-10, UC-F004-06)', async () => {
      const { raiz } = await abrirComPedido();
      expect(raiz.textContent).toContain('Recolha: Maia · Destino: Felgueiras');
      expect(botao(raiz, 'Cancelar pedido').getAttribute('aria-label')).toBe(
        'Cancelar pedido de Porto para Felgueiras',
      );
    });

    // Desenho A (W4): a ligação ao detalhe tem a hora e a linha com dois nós (sem a seta); o
    // estado vai num distintivo, com a data completa ao lado.
    it('cada pedido liga ao detalhe com a hora e a linha com dois nós', async () => {
      const { raiz } = await abrirComPedido();
      const ligacao = raiz.querySelector(`.item-viagem h2 a[href="/pesquisa/${viagemId}"]`)!;
      expect(ligacao.querySelector('.hora')?.textContent).toBe(formatarHora(futuro));
      expect(
        ligacao.querySelector('app-linha-viagem')?.textContent?.replace(/\s+/g, ' ').trim(),
      ).toBe('Origem: Porto, destino: Felgueiras');
      expect(ligacao.textContent).not.toContain('→');
      const dados = raiz.querySelector('.dados-viagem')!;
      expect(dados.querySelector('.estado')?.textContent).toBe('Pendente');
      expect(dados.textContent?.replace(/\s+/g, ' ')).toContain(
        'Pendente · partida ' + formatarPartida(futuro),
      );
      expect(raiz.querySelector('.pedido-fechado')).toBeNull();
    });

    it('um pedido rejeitado fica a cinzento, com o estado escrito', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Rejeitada' });
      const item = raiz.querySelector('.item-viagem')!;
      expect(item.classList).toContain('pedido-fechado');
      expect(item.querySelector('.estado')?.textContent).toBe('Rejeitada');
    });

    it('um pedido cancelado fica a cinzento, com o estado escrito', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Cancelada' });
      const item = raiz.querySelector('.item-viagem')!;
      expect(item.classList).toContain('pedido-fechado');
      expect(item.querySelector('.estado')?.textContent).toBe('Cancelada');
    });

    it('um pedido aceite não fica a cinzento', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Aceite' });
      expect(raiz.querySelector('.item-viagem')?.classList).not.toContain('pedido-fechado');
    });

    it('sem pedidos liga à pesquisa (RC24-10, UC-F004-06 A1)', async () => {
      const { raiz } = await abrir('/participacoes', null);
      expect(raiz.textContent).toContain('Não existem pedidos.');
      expect(raiz.querySelector('a[href="/pesquisa"]')?.textContent).toContain('Pesquisar viagens');
    });

    it('o 409 do cancelamento mostra o texto da API e relê a lista, mantendo o erro (O3)', async () => {
      const { harness, raiz } = await abrirComPedido({ estado: 'Aceite' });
      botao(raiz, 'Cancelar pedido').click();
      http
        .expectOne(base + '/participacoes/pedido-9/cancelar')
        .flush(RESPOSTAS_API.naoCancelavel, { status: 409, statusText: 'Conflict' });
      harness.detectChanges();
      // A lista é pedida de novo: a viagem já partiu e o aceite deixa de ser cancelável.
      http
        .expectOne((r) => r.url === base + '/historico')
        .flush({
          ...historicoVazio(1),
          pedidosEfetuados: [{ ...efetuado, estado: 'Aceite', partidaEm: passado }],
        });
      harness.detectChanges();
      expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
        RESPOSTAS_API.naoCancelavel.erro,
      );
      expect(raiz.textContent).toContain('Aceite');
      expect(
        [...raiz.querySelectorAll('button')].some((b) => b.textContent?.includes('Cancelar')),
      ).toBeFalse();
    });

    it('um pedido aceite de uma viagem que já partiu não tem botão de cancelar (RF-F004-16)', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Aceite', partidaEm: passado });
      expect(raiz.textContent).toContain('Aceite');
      expect(
        [...raiz.querySelectorAll('button')].some((b) => b.textContent?.includes('Cancelar')),
      ).toBeFalse();
    });

    it('um pedido pendente cancela-se mesmo depois da hora de partida', async () => {
      const { raiz } = await abrirComPedido({ partidaEm: passado });
      expect(botao(raiz, 'Cancelar pedido')).toBeTruthy();
    });

    it('um pedido aceite de uma viagem futura tem botão de cancelar', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Aceite' });
      expect(botao(raiz, 'Cancelar pedido')).toBeTruthy();
    });

    it('pedidos rejeitados ou cancelados não têm botão de cancelar', async () => {
      const { raiz } = await abrirComPedido({ estado: 'Rejeitada' });
      expect(
        [...raiz.querySelectorAll('button')].some((b) => b.textContent?.includes('Cancelar')),
      ).toBeFalse();
    });

    it('um aviso do hub volta a pedir a lista em fundo', async () => {
      const { harness, raiz } = await abrirComPedido();
      TestBed.inject(TempoRealService).avisarAlteracaoLocal();
      http
        .expectOne((r) => r.url === base + '/historico')
        .flush({ ...historicoVazio(1), pedidosEfetuados: [{ ...efetuado, estado: 'Aceite' }] });
      harness.detectChanges();
      expect(raiz.textContent).toContain('Aceite');
    });
  });

  it('mostra o erro da API tal como vem no campo erro', async () => {
    const { harness, raiz } = await abrir('/participacoes/' + viagemId, detalhe());
    escrever(raiz, 'recolha', 'Maia');
    harness.detectChanges();
    botao(raiz, 'Simular impacto').click();
    http
      .expectOne(base + `/viagens/${viagemId}/simular-pedido`)
      .flush(
        { erro: 'Já existe um pedido ou participação ativa nesta viagem.' },
        { status: 409, statusText: 'Conflict' },
      );
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
      'Já existe um pedido ou participação ativa nesta viagem.',
    );
  });
});
