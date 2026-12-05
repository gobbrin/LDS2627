import { HttpRequest, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { SessaoService } from '../../core/sessao.service';
import { formatarHora, formatarPartida } from '../../shared/datas';
import { HistoricoResultado, ViagemHistorico } from '../../shared/models/historico';
import { PedidoHistorico } from '../../shared/models/participacao';
import { RESPOSTAS_API } from '../../../testing/respostas-api';
import { descricaoDoFoco } from '../../../testing/acessibilidade';
import { CLASSIFICACAO_INVALIDA } from './avaliar-participante.component';

/**
 * Alinhamento do histórico e das avaliações (I076) ao contrato da I112: histórico paginado com
 * `totais`; a avaliação própria lê-se em `/minha` (404 = ainda não avaliou) e altera-se com PUT.
 */
describe('Histórico e avaliações alinhados ao contrato da I112', () => {
  const base = 'http://localhost:5100/api/v1';
  const passageiro = '55555555-5555-4555-8555-555555555555';
  let http: HttpTestingController;
  /** 404 de `/minha`: ainda não há avaliação própria. */
  const semAvaliacao = { erro: 'Não existe uma avaliação sua para este utilizador.' };

  const pedidoHistorico = (r: HttpRequest<unknown>) => r.url === base + '/historico';
  const concluida = (): ViagemHistorico => ({
    id: 'v-1',
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: '2026-11-10T08:00:00Z',
    estado: 'Concluida',
    lugaresOferecidos: 3,
    participacaoId: null,
    estadoParticipacao: null,
  });
  /** Pedido no histórico (efetuado ou recebido). */
  const pedido = (id: string): PedidoHistorico => ({
    id,
    viagemId: 'v-1',
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: '2026-11-10T08:00:00Z',
    criadoEm: '2026-11-09T08:00:00Z',
    estado: 'Pendente',
    pontoRecolha: null,
    pontoDestino: null,
  });
  const historico = (alteracoes: Partial<HistoricoResultado> = {}): HistoricoResultado => ({
    pagina: 1,
    tamanho: 20,
    totais: {
      viagensComoCondutor: 1,
      viagensComoPassageiro: 0,
      pedidosEfetuados: 0,
      pedidosRecebidos: 0,
      notificacoes: 0,
      avisos: 0,
    },
    viagensComoCondutor: [concluida()],
    viagensComoPassageiro: [],
    pedidosEfetuados: [],
    pedidosRecebidos: [],
    notificacoes: [],
    avisos: [],
    ...alteracoes,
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
    http.verify();
    TestBed.inject(SessaoService).terminar();
  });

  async function abrir(resposta = historico()) {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/historico');
    harness.detectChanges();
    const pedido = http.expectOne(pedidoHistorico);
    expect(pedido.request.params.get('pagina')).toBe('1');
    expect(pedido.request.params.get('tamanho')).toBe('20');
    pedido.flush(resposta);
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

  /** Abre o formulário de avaliação da viagem concluída e escolhe o passageiro. */
  async function escolherPassageiro(harness: RouterTestingHarness, raiz: HTMLElement) {
    botao(raiz, 'Avaliar participantes').click();
    // O formulário é um componente próprio: só pede os passageiros depois de ser desenhado.
    harness.detectChanges();
    http
      .expectOne(base + '/viagens/v-1/passageiros')
      .flush([{ id: 'p-1', passageiroId: passageiro, nome: 'Rui', recolha: null, destino: null }]);
    harness.detectChanges();
    await harness.fixture.whenStable();
    const select = raiz.querySelector<HTMLSelectElement>('select')!;
    select.value = select.options[1].value;
    select.dispatchEvent(new Event('change'));
    harness.detectChanges();
  }

  it('calcula as páginas pela lista mais comprida dos totais', async () => {
    const { raiz } = await abrir(
      historico({ totais: { ...historico().totais, notificacoes: 41 } }),
    );
    expect(raiz.textContent).toContain('Página 1 de 3');
  });

  it('nas páginas seguintes uma lista que já acabou diz «Sem mais registos nesta página.» (RC27-D2)', async () => {
    // 1 viagem como condutor e 45 notificações: 3 páginas; na 2.ª, a lista de viagens já acabou.
    const totais = { ...historico().totais, notificacoes: 45 };
    const { harness, raiz } = await abrir(historico({ totais }));
    expect(raiz.textContent).toContain('Sem registos.');

    botao(raiz, 'Seguinte').click();
    await harness.fixture.whenStable();
    const segunda = http.expectOne(pedidoHistorico);
    expect(segunda.request.params.get('pagina')).toBe('2');
    segunda.flush(historico({ pagina: 2, totais, viagensComoCondutor: [] }));
    harness.detectChanges();
    await harness.fixture.whenStable();
    // RC27-09: a página fica no URL e o foco vai para o título.
    expect(TestBed.inject(Router).url).toBe('/historico?pagina=2');
    expect(document.activeElement?.id).toBe('titulo-historico');

    expect(raiz.textContent).toContain('Sem mais registos nesta página.');
    expect(raiz.textContent).not.toContain('Sem viagens.');
    expect(raiz.textContent).not.toContain('Sem registos.');
  });

  it('sem avaliação própria (404 em /minha) cria a avaliação com POST', async () => {
    const { harness, raiz } = await abrir();
    await escolherPassageiro(harness, raiz);
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush(
        { erro: 'Não existe uma avaliação sua para este utilizador.' },
        { status: 404, statusText: 'Not Found' },
      );
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')).toBeNull();

    botao(raiz, 'Publicar avaliação').click();
    const criar = http.expectOne(base + '/avaliacoes');
    expect(criar.request.method).toBe('POST');
    expect(criar.request.body).toEqual({
      viagemId: 'v-1',
      avaliadoId: passageiro,
      classificacao: 5,
    });
    criar.flush({ classificacao: 5, data: '2026-11-20T10:00:00Z' });
    harness.detectChanges();
    expect(raiz.textContent).toContain('Avaliação guardada.');
  });

  it('com avaliação própria mostra-a e altera-a com PUT só com a classificação', async () => {
    const { harness, raiz } = await abrir();
    await escolherPassageiro(harness, raiz);
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush({ classificacao: 3, data: '2026-11-15T10:00:00Z' });
    harness.detectChanges();
    expect(raiz.textContent).toContain('A tua avaliação atual: 3 em 5');
    expect(raiz.textContent).toContain('avaliado em');

    botao(raiz, 'Alterar avaliação').click();
    const alterar = http.expectOne(base + `/avaliacoes/utilizadores/${passageiro}`);
    expect(alterar.request.method).toBe('PUT');
    expect(alterar.request.body).toEqual({ classificacao: 3 });
    alterar.flush({ classificacao: 3, data: '2026-11-20T10:00:00Z' });
  });

  it('o passageiro avalia o condutor e os outros aceites, nunca a si próprio', async () => {
    const comoPassageiro = {
      ...concluida(),
      lugaresOferecidos: null,
      participacaoId: 'part-1',
      estadoParticipacao: 'Aceite',
    };
    const { harness, raiz } = await abrir(
      historico({ viagensComoCondutor: [], viagensComoPassageiro: [comoPassageiro] }),
    );
    botao(raiz, 'Avaliar participantes').click();
    harness.detectChanges();
    http.expectOne(base + '/viagens/v-1').flush({
      id: 'v-1',
      condutorId: 'condutor-1',
      condutor: { id: 'condutor-1', nome: 'Ana Silva', classificacaoMedia: null },
    });
    http.expectOne(base + '/viagens/v-1/passageiros').flush([
      { id: 'p-1', passageiroId: 'aluno-1', nome: 'Eu', recolha: null, destino: null },
      { id: 'p-2', passageiroId: passageiro, nome: 'Rui', recolha: null, destino: null },
    ]);
    harness.detectChanges();
    const opcoes = [...raiz.querySelectorAll('option')].map((o) => o.textContent?.trim());
    expect(opcoes).toEqual(['Selecionar', 'Ana Silva', 'Rui']);
  });

  it('uma falha em /minha (não 404) mostra o erro', async () => {
    const { harness, raiz } = await abrir();
    await escolherPassageiro(harness, raiz);
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush({ erro: 'Ocorreu um erro inesperado.' }, { status: 500, statusText: 'Erro' });
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')).not.toBeNull();
  });

  it('uma avaliação repetida mostra o 409, relê /minha e passa a «Alterar avaliação» (RC27-03)', async () => {
    const { harness, raiz } = await abrir();
    await escolherPassageiro(harness, raiz);
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush(semAvaliacao, { status: 404, statusText: 'Not Found' });
    harness.detectChanges();
    botao(raiz, 'Publicar avaliação').click();
    http
      .expectOne(base + '/avaliacoes')
      .flush(RESPOSTAS_API.avaliacaoJaExiste, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush({ classificacao: 3, data: '2026-11-15T10:00:00Z' });
    harness.detectChanges();
    expect(raiz.querySelector('[role="alert"]')?.textContent).toContain(
      RESPOSTAS_API.avaliacaoJaExiste.erro,
    );
    expect(raiz.textContent).toContain('A tua avaliação atual: 3 em 5');
    expect(botao(raiz, 'Alterar avaliação')).toBeTruthy();
  });

  it('ignora a resposta de /minha de uma pessoa que já não está escolhida', async () => {
    const outroPassageiro = '66666666-6666-4666-8666-666666666666';
    const { harness, raiz } = await abrir();
    botao(raiz, 'Avaliar participantes').click();
    harness.detectChanges();
    http.expectOne(base + '/viagens/v-1/passageiros').flush([
      { id: 'p-1', passageiroId: passageiro, nome: 'Rui', recolha: null, destino: null },
      { id: 'p-2', passageiroId: outroPassageiro, nome: 'Ana', recolha: null, destino: null },
    ]);
    harness.detectChanges();
    await harness.fixture.whenStable();
    // Escolhe o Rui (já avaliado) e logo a Ana (por avaliar), antes de chegar a primeira resposta.
    const select = raiz.querySelector<HTMLSelectElement>('select')!;
    for (const indice of [1, 2]) {
      select.value = select.options[indice].value;
      select.dispatchEvent(new Event('change'));
      harness.detectChanges();
    }
    const doRui = http.expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`);
    const daAna = http.expectOne(base + `/avaliacoes/utilizadores/${outroPassageiro}/minha`);
    // A resposta da Ana chega primeiro; a do Rui, atrasada, não pode substituí-la.
    daAna.flush(semAvaliacao, { status: 404, statusText: 'Not Found' });
    doRui.flush({ classificacao: 3, data: '2026-11-15T10:00:00Z' });
    harness.detectChanges();
    expect(raiz.textContent).not.toContain('A tua avaliação atual');

    botao(raiz, 'Publicar avaliação').click();
    const criar = http.expectOne(base + '/avaliacoes');
    expect(criar.request.method).toBe('POST');
    expect(criar.request.body).toEqual({
      viagemId: 'v-1',
      avaliadoId: outroPassageiro,
      classificacao: 5,
    });
    criar.flush({ classificacao: 5, data: '2026-11-20T10:00:00Z' });
  });

  it('só publica classificações inteiras de 1 a 5; outra dá o erro junto do campo e foca-o (RC27-07)', async () => {
    const { harness, raiz } = await abrir();
    await escolherPassageiro(harness, raiz);
    http
      .expectOne(base + `/avaliacoes/utilizadores/${passageiro}/minha`)
      .flush(semAvaliacao, { status: 404, statusText: 'Not Found' });
    for (const valor of ['0', '6', '2.5']) {
      const campo = raiz.querySelector<HTMLInputElement>('input[name="classificacao"]')!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
      harness.detectChanges();
      expect(botao(raiz, 'Publicar avaliação').disabled).withContext(valor).toBeFalse();
      botao(raiz, 'Publicar avaliação').click();
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(document.activeElement?.id).withContext(valor).toBe('classificacao');
      expect(descricaoDoFoco()).withContext(valor).toContain(CLASSIFICACAO_INVALIDA);
    }
    // Nenhum POST (o afterEach confirma).
  });

  it('sem participante escolhido, publicar foca a escolha e diz o que falta (RC27-07)', async () => {
    const { harness, raiz } = await abrir();
    botao(raiz, 'Avaliar participantes').click();
    harness.detectChanges();
    http.expectOne(base + '/viagens/v-1/passageiros').flush([]);
    harness.detectChanges();
    botao(raiz, 'Publicar avaliação').click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(document.activeElement?.id).toBe('pessoa');
    expect(descricaoDoFoco()).toContain('Escolhe o participante a avaliar.');
  });

  it('abrir a avaliação leva o foco ao formulário; «Fechar» esconde-o e devolve o foco ao título (RC27-06)', async () => {
    const { harness, raiz } = await abrir();
    botao(raiz, 'Avaliar participantes').click();
    harness.detectChanges();
    http.expectOne(base + '/viagens/v-1/passageiros').flush([]);
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(document.activeElement?.id).toBe('titulo-avaliar');
    botao(raiz, 'Fechar').click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    expect(raiz.querySelector('app-avaliar-participante')).toBeNull();
    expect(document.activeElement?.id).toBe('titulo-historico');
  });

  it('enquanto o histórico não chega mostra «A carregar o histórico…» (RC27-09)', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/historico');
    harness.detectChanges();
    const raiz = harness.routeNativeElement as HTMLElement;
    expect(raiz.querySelector('[role="status"]')?.textContent).toContain('A carregar o histórico…');
    http.expectOne(pedidoHistorico).flush(historico());
    harness.detectChanges();
    expect(raiz.textContent).not.toContain('A carregar o histórico…');
  });

  it('abrir com ?pagina=2 pede a página 2 (RC27-09)', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/historico?pagina=2');
    const pedido = http.expectOne(pedidoHistorico);
    expect(pedido.request.params.get('pagina')).toBe('2');
    pedido.flush(historico({ pagina: 2 }));
  });

  it('mostra o conteúdo das seis listas (achado novo de 27/11)', async () => {
    const passageiroEm = (participacaoId: string, estadoParticipacao: string) => ({
      ...concluida(),
      id: 'v-2',
      origem: 'Braga',
      destino: 'Porto',
      lugaresOferecidos: null,
      participacaoId,
      estadoParticipacao,
    });
    const { raiz } = await abrir(
      historico({
        totais: { ...historico().totais, viagensComoPassageiro: 2 },
        // A mesma viagem duas vezes (cancelou e voltou a ser aceite): duas linhas (RC27-08).
        viagensComoPassageiro: [passageiroEm('pa-1', 'Cancelada'), passageiroEm('pa-2', 'Aceite')],
        pedidosEfetuados: [
          { ...pedido('pe-1'), origem: 'Braga', destino: 'Porto', estado: 'Aceite' },
        ],
        pedidosRecebidos: [{ ...pedido('pr-1'), origem: 'Porto', destino: 'Lousada' }],
        notificacoes: [
          {
            id: 'n-1',
            viagemId: null,
            remetenteId: null,
            tipo: 'PedidoAceite',
            titulo: 'Pedido aceite',
            conteudo: 'O teu pedido foi aceite.',
            lidaEm: null,
            criadaEm: '2026-11-10T08:00:00Z',
          },
        ],
        avisos: [
          { id: 'a-1', viagemId: 'v-1', conteudo: 'Saio às 8h.', criadoEm: '2026-11-10T07:00:00Z' },
        ],
      }),
    );
    const texto = raiz.textContent!.replace(/\s+/g, ' ');
    // Viagens: na linha com dois nós (desenho A, W4); os pedidos continuam com a seta.
    expect(texto).toContain('Origem: Porto, destino: Felgueiras');
    expect(raiz.querySelectorAll('a[href="/pesquisa/v-2"]').length).toBe(2);
    expect(texto).toContain('participação Cancelada');
    expect(texto).toContain('participação Aceite');
    // Avaliar só na participação aceite de uma viagem concluída (RC27-17).
    expect(
      [...raiz.querySelectorAll('button')].filter((b) => b.textContent?.includes('Avaliar')).length,
    ).toBe(2);
    expect(texto).toContain('Braga → Porto · Aceite');
    expect(texto).toContain('Porto → Lousada');
    expect(texto).toContain('Pedido aceite: O teu pedido foi aceite.');
    expect(texto).toContain('Saio às 8h.');
  });

  // Desenho A (W4): as viagens ligam ao detalhe com a hora e a linha com dois nós (sem a seta);
  // a data completa e o estado ficam ao lado; uma lista vazia continua com o texto de sempre.
  it('as viagens mostram a hora e a linha com dois nós, com a data e o estado ao lado', async () => {
    const { raiz } = await abrir();
    const ligacao = raiz.querySelector('.lista-viagens .item-viagem h3 a[href="/pesquisa/v-1"]')!;
    expect(ligacao.querySelector('.hora')?.textContent).toBe(formatarHora(concluida().partidaEm));
    const linha = ligacao.querySelector('app-linha-viagem')!;
    expect(linha.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Origem: Porto, destino: Felgueiras',
    );
    expect(ligacao.textContent).not.toContain('→');
    const dados = raiz.querySelector('.dados-viagem')!.textContent!.replace(/\s+/g, ' ');
    expect(dados).toContain(formatarPartida(concluida().partidaEm) + ' · Concluída');
    // Só a lista do condutor tem viagens: a do passageiro diz «Sem viagens.» fora de uma lista.
    expect(raiz.querySelectorAll('.lista-viagens').length).toBe(1);
    expect(raiz.textContent).toContain('Sem viagens.');
  });

  it('não oferece avaliar numa viagem como condutor que não está concluída (RC27-17)', async () => {
    const { raiz } = await abrir(
      historico({ viagensComoCondutor: [{ ...concluida(), estado: 'Ativa' }] }),
    );
    expect(raiz.textContent).not.toContain('Avaliar participantes');
  });
});
