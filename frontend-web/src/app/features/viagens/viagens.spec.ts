import { HttpRequest, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FormControl, FormGroup } from '@angular/forms';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';
import { CONFIGURACAO } from '../../core/configuracao';
import { autenticacaoInterceptor, erroInterceptor } from '../../core/interceptors';
import { NotificacaoUiService } from '../../core/notificacao-ui.service';
import { SessaoService } from '../../core/sessao.service';
import { DetalhesViagem, ViagemDoCondutor } from '../../shared/models/viagem';
import {
  formatarPartida,
  formatarRota,
  paraCamposPortugal,
  paraPartidaUtc,
  partidaFutura,
  textoLugaresDisponiveis,
} from '../../shared/datas';
import { alertasDeCampo, descricaoDoFoco } from '../../../testing/acessibilidade';

describe('I071 — viagens do condutor', () => {
  const base = 'http://localhost:5100/api/v1';
  const urlViagens = base + '/viagens';
  const urlMinhas = urlViagens + '/minhas';
  // Contrato I112: GET /viagens/minhas é paginado ({ total, pagina, tamanho, viagens }).
  const pedidoMinhas = (pedido: HttpRequest<unknown>) => pedido.url === urlMinhas;
  const paginaMinhas = (viagens: ViagemDoCondutor[]) => ({
    total: viagens.length,
    pagina: 1,
    tamanho: 20,
    viagens,
  });
  const id = '11111111-1111-4111-8111-111111111111';
  const urlViagem = `${urlViagens}/${id}`;
  const condutor = 'aluno-1';
  const futuro = new Date(Date.now() + 7 * 24 * 3600 * 1000).toISOString();
  const passado = new Date(Date.now() - 3600 * 1000).toISOString();

  const detalhes = (alteracoes: Partial<DetalhesViagem> = {}): DetalhesViagem => ({
    id,
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: futuro,
    lugaresDisponiveis: 3,
    lugaresOferecidos: 4,
    estado: 'Ativa',
    distanciaKm: 52.4,
    duracaoMinutos: 75,
    condutorId: condutor,
    condutor: null,
    pontosAdicionais: 0,
    estimativaCusto: null,
    estimativaIndisponivelMotivo: null,
    minhaParticipacao: null,
    ...alteracoes,
  });
  const resumo = (alteracoes: Partial<ViagemDoCondutor> = {}): ViagemDoCondutor => ({
    id,
    origem: 'Porto',
    destino: 'Felgueiras',
    partidaEm: futuro,
    lugaresOferecidos: 4,
    lugaresDisponiveis: 3,
    ...alteracoes,
  });

  let http: HttpTestingController;
  let ui: NotificacaoUiService;
  const recusar = (
    url: string | ((pedido: HttpRequest<unknown>) => boolean),
    status: number,
    erro: string,
  ) => http.expectOne(url).flush({ erro }, { status, statusText: 'Erro' });
  const botao = (raiz: HTMLElement, texto: string) =>
    [...raiz.querySelectorAll('button')].find((b) => b.textContent?.includes(texto));
  const preencher = (raiz: HTMLElement, id: string, valor: string) => {
    const campo = raiz.querySelector<HTMLInputElement>(`#${id}`)!;
    campo.value = valor;
    campo.dispatchEvent(new Event('input'));
    campo.dispatchEvent(new Event('blur'));
  };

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
      accessToken: `a.${btoa(JSON.stringify({ sub: condutor, exp: Math.floor(Date.now() / 1000) + 3600 }))}.c`,
      expiresIn: 3600,
    });
  });
  afterEach(() => {
    http.verify();
    TestBed.inject(SessaoService).terminar();
  });

  describe('funções auxiliares', () => {
    it('converte a hora de Portugal para UTC com Z e de volta', () => {
      const utc = paraPartidaUtc('2030-05-10', '10:30');
      expect(utc).toBe('2030-05-10T09:30:00.000Z');
      expect(paraCamposPortugal(utc)).toEqual({ data: '2030-05-10', hora: '10:30' });
    });
    it('RNF-FIA-04: 09:00 de Lisboa é 09:00 no inverno e no verão', () => {
      expect(paraPartidaUtc('2030-01-15', '09:00')).toBe('2030-01-15T09:00:00.000Z');
      expect(paraPartidaUtc('2030-07-15', '09:00')).toBe('2030-07-15T08:00:00.000Z');
      expect(formatarPartida('2030-01-15T09:00:00Z')).toContain('09:00');
      expect(formatarPartida('2030-07-15T08:00:00Z')).toContain('09:00');
      expect(paraCamposPortugal('2030-07-15T08:00:00Z').hora).toBe('09:00');
    });
    it('passa de dia na hora de Portugal e mostra a meia-noite como 00', () => {
      expect(paraCamposPortugal('2030-06-30T23:30:00Z')).toEqual({
        data: '2030-07-01',
        hora: '00:30',
      });
    });
    it('nas mudanças de hora, usa a primeira hora repetida e avança a que não existe', () => {
      expect(paraPartidaUtc('2030-10-27', '01:30')).toBe('2030-10-27T00:30:00.000Z');
      expect(paraPartidaUtc('2030-10-27', '03:00')).toBe('2030-10-27T03:00:00.000Z');
      expect(paraPartidaUtc('2030-03-31', '01:30')).toBe('2030-03-31T01:30:00.000Z');
      expect(paraPartidaUtc('2030-03-31', '09:00')).toBe('2030-03-31T08:00:00.000Z');
    });
    it('formata a rota com os dados que existirem', () => {
      expect(formatarRota(52.4, 75)).toBe('52,4 km · cerca de 1 h 15 min');
      expect(formatarRota(null, 25)).toBe('cerca de 25 min');
      expect(formatarRota(10, null)).toBe('10,0 km');
      expect(formatarRota(null, null)).toBe('');
    });
    // Desenho A, decisão 4 (01/12): com o total oferecido, o plural segue o total.
    it('escreve os lugares disponíveis de um total no singular ou no plural do total', () => {
      expect(textoLugaresDisponiveis(1, 1)).toBe('1 de 1 lugar disponível');
      expect(textoLugaresDisponiveis(0, 1)).toBe('0 de 1 lugar disponível');
      expect(textoLugaresDisponiveis(1, 3)).toBe('1 de 3 lugares disponíveis');
      expect(textoLugaresDisponiveis(1)).toBe('1 lugar disponível');
      expect(textoLugaresDisponiveis(2)).toBe('2 lugares disponíveis');
    });
    it('o validador da partida deixa os campos vazios para o required', () => {
      const validador = partidaFutura('data');
      expect(validador({ parent: null, value: '10:00' } as never)).toBeNull();
    });
    // I089: a data só se usa se for texto; antes um valor de outro tipo passava por String().
    it('o validador da partida ignora uma data que não seja texto', () => {
      const hora = new FormControl('10:00', { nonNullable: true });
      new FormGroup({ data: new FormControl<unknown>(20261201), hora });
      expect(partidaFutura('data')(hora)).toBeNull();
    });
  });

  describe('lista', () => {
    async function abrir() {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens');
      harness.detectChanges();
      return { harness, raiz: harness.routeNativeElement as HTMLElement };
    }

    it('mostra o carregamento e depois o estado e os lugares de cada viagem', async () => {
      const { harness, raiz } = await abrir();
      expect(raiz.querySelector('[role=status]')?.textContent).toContain('A carregar');
      http.expectOne(pedidoMinhas).flush(paginaMinhas([resumo()]));
      harness.detectChanges();
      expect(raiz.textContent).toContain('Porto');
      expect(raiz.textContent).toContain('Ativa');
      expect(raiz.textContent).toContain('3 de 4 lugares disponíveis');
      expect(raiz.querySelector('.lista-viagens a')?.getAttribute('href')).toBe(
        `/viagens/${id}/editar`,
      );
    });

    it('com 1 lugar oferecido escreve «1 de 1 lugar disponível»', async () => {
      const { harness, raiz } = await abrir();
      http
        .expectOne(pedidoMinhas)
        .flush(paginaMinhas([resumo({ lugaresOferecidos: 1, lugaresDisponiveis: 1 })]));
      harness.detectChanges();
      expect(raiz.querySelector('.dados-viagem')?.textContent).toContain('1 de 1 lugar disponível');
      expect(raiz.textContent).not.toContain('lugares');
    });

    // Desenho A (W4): a hora à esquerda e a origem e o destino na linha com dois nós; a data
    // completa continua no texto; o título não é uma ligação.
    it('cada viagem mostra a hora e a linha com dois nós, sem a seta', async () => {
      const { harness, raiz } = await abrir();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([resumo()]));
      harness.detectChanges();
      const titulo = raiz.querySelector('.item-viagem h2')!;
      expect(titulo.querySelector('.hora')?.textContent).toBe(paraCamposPortugal(futuro).hora);
      const linha = titulo.querySelector('app-linha-viagem')!;
      expect(linha.querySelector('[aria-hidden="true"]')?.textContent).toBe('');
      expect(linha.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'Origem: Porto, destino: Felgueiras',
      );
      expect(titulo.querySelector('a')).toBeNull();
      expect(titulo.textContent).not.toContain('→');
      expect(raiz.querySelector('.dados-viagem')?.textContent).toContain(formatarPartida(futuro));
    });

    it('não oferece a eliminação permanente', async () => {
      const { harness, raiz } = await abrir();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([resumo()]));
      harness.detectChanges();
      expect(raiz.textContent?.toLowerCase()).not.toContain('eliminar');
    });

    it('explica quando não há viagens e deixa criar uma', async () => {
      const { harness, raiz } = await abrir();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
      harness.detectChanges();
      expect(raiz.textContent).toContain('Ainda não tens viagens ativas.');
      expect(raiz.querySelector('a.primary')?.getAttribute('href')).toBe('/viagens/nova');
    });

    it('mostra o erro e volta a tentar', async () => {
      const { harness, raiz } = await abrir();
      recusar(pedidoMinhas, 500, 'x');
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('erro no servidor');
      botao(raiz, 'Tentar novamente')!.click();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')).toBeNull();
    });

    // Contrato da I112: paginação de GET /viagens/minhas.
    it('pede a lista paginada e muda de página pelo total da API', async () => {
      const { harness, raiz } = await abrir();
      const primeira = http.expectOne(pedidoMinhas);
      expect(primeira.request.params.get('pagina')).toBe('1');
      expect(primeira.request.params.get('tamanho')).toBe('20');
      primeira.flush({ ...paginaMinhas([resumo()]), total: 25 });
      harness.detectChanges();
      expect(raiz.textContent).toContain('Página 1 de 2');
      botao(raiz, 'Seguinte')!.click();
      await harness.fixture.whenStable();
      const segunda = http.expectOne(pedidoMinhas);
      expect(segunda.request.params.get('pagina')).toBe('2');
      segunda.flush({ ...paginaMinhas([resumo()]), total: 25, pagina: 2 });
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(raiz.textContent).toContain('Página 2 de 2');
    });

    // RC22-08: a página fica no URL e o foco não se perde ao mudar de página.
    it('põe a página no URL e passa o foco ao título depois de mudar de página', async () => {
      const { harness, raiz } = await abrir();
      http.expectOne(pedidoMinhas).flush({ ...paginaMinhas([resumo()]), total: 25 });
      harness.detectChanges();
      botao(raiz, 'Seguinte')!.click();
      await harness.fixture.whenStable();
      expect(TestBed.inject(Router).url).toBe('/viagens?pagina=2');
      http.expectOne(pedidoMinhas).flush({ ...paginaMinhas([resumo()]), total: 25, pagina: 2 });
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(document.activeElement?.id).toBe('titulo-minhas-viagens');
    });

    it('abre na página indicada no URL', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens?pagina=2');
      const pedido = http.expectOne(pedidoMinhas);
      expect(pedido.request.params.get('pagina')).toBe('2');
      pedido.flush({ ...paginaMinhas([resumo()]), total: 25, pagina: 2 });
    });

    // RC22-08: «Gerir viagem» leva a página no endereço e «Voltar» regressa a ela.
    it('gerir uma viagem da página 2 e voltar regressa à página 2', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens?pagina=2');
      http.expectOne(pedidoMinhas).flush({ ...paginaMinhas([resumo()]), total: 25, pagina: 2 });
      harness.detectChanges();
      const gerir = harness.routeNativeElement!.querySelector('.lista-viagens a')!;
      expect(gerir.getAttribute('href')).toBe(`/viagens/${id}/editar?pagina=2`);
      await harness.navigateByUrl(gerir.getAttribute('href')!);
      http.expectOne(urlViagem).flush(detalhes());
      harness.detectChanges();
      const voltar = [...harness.routeNativeElement!.querySelectorAll('a')].find(
        (a) => a.textContent?.trim() === 'Voltar às minhas viagens',
      )!;
      expect(voltar.getAttribute('href')).toBe('/viagens?pagina=2');
    });

    it('se a página do URL já não existir, vai para a última', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens?pagina=2');
      http.expectOne(pedidoMinhas).flush({ ...paginaMinhas([]), total: 20, pagina: 2 });
      await harness.fixture.whenStable();
      expect(TestBed.inject(Router).url).toBe('/viagens?pagina=1');
      const pedido = http.expectOne(pedidoMinhas);
      expect(pedido.request.params.get('pagina')).toBe('1');
      pedido.flush({ ...paginaMinhas([resumo()]), total: 20 });
    });

    // RC22-05 (WCAG 2.5.3): o nome acessível começa pela etiqueta visível.
    it('o nome acessível de «Gerir viagem» contém a etiqueta visível', async () => {
      const { harness, raiz } = await abrir();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([resumo()]));
      harness.detectChanges();
      const ligacao = raiz.querySelector('.lista-viagens a')!;
      expect(ligacao.textContent?.trim()).toBe('Gerir viagem');
      expect(ligacao.getAttribute('aria-label')).toBe('Gerir viagem de Porto para Felgueiras');
    });
  });

  describe('criação', () => {
    async function abrir() {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens/nova');
      harness.detectChanges();
      return { harness, raiz: harness.routeNativeElement as HTMLElement };
    }
    function preencherValido(raiz: HTMLElement) {
      preencher(raiz, 'origem', '  Porto ');
      preencher(raiz, 'destino', 'Felgueiras');
      preencher(raiz, 'data', '2030-05-10');
      preencher(raiz, 'hora', '10:30');
      preencher(raiz, 'lugares', '3');
    }
    const submeter = (raiz: HTMLElement) => botao(raiz, 'Criar viagem')!.click();

    it('envia a viagem em UTC, mostra a rota e volta à lista', async () => {
      const { harness, raiz } = await abrir();
      preencherValido(raiz);
      submeter(raiz);
      harness.detectChanges();
      const pedido = http.expectOne(urlViagens);
      expect(pedido.request.method).toBe('POST');
      expect(pedido.request.body).toEqual({
        origem: 'Porto',
        destino: 'Felgueiras',
        partidaEm: '2030-05-10T09:30:00.000Z',
        lugares: 3,
      });
      expect(botao(raiz, 'A criar a viagem…')?.disabled).toBeTrue();
      pedido.flush({ id, distanciaKm: 52.4, duracaoMinutos: 75 });
      await harness.fixture.whenStable();
      expect(TestBed.inject(Router).url).toBe('/viagens');
      expect(ui.mensagem()?.texto).toBe('Viagem criada. Rota: 52,4 km · cerca de 1 h 15 min.');
      http.expectOne(pedidoMinhas).flush(paginaMinhas([resumo()]));
    });

    it('não menciona a rota quando a API não a devolve', async () => {
      const { harness, raiz } = await abrir();
      preencherValido(raiz);
      submeter(raiz);
      http.expectOne(urlViagens).flush({ id, distanciaKm: null, duracaoMinutos: null });
      await harness.fixture.whenStable();
      expect(ui.mensagem()?.texto).toBe('Viagem criada.');
      http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
    });

    it('não oferece recorrência nem dados do veículo (RR-05, RR-10)', async () => {
      const { raiz } = await abrir();
      const ids = [...raiz.querySelectorAll('input')].map((campo) => campo.id);
      expect(ids).toEqual(['origem', 'destino', 'data', 'hora', 'lugares']);
    });

    it('rejeita dados inválidos sem chamar a API', async () => {
      const { harness, raiz } = await abrir();
      preencher(raiz, 'lugares', '');
      submeter(raiz);
      harness.detectChanges();
      for (const texto of [
        'Indica a origem.',
        'Indica o destino.',
        'Indica a data da viagem.',
        'Indica a hora da viagem.',
        'Indica o número de lugares.',
      ])
        expect(raiz.textContent).toContain(texto);
      expect(raiz.querySelector('#origem')?.getAttribute('aria-invalid')).toBe('true');
    });

    // RC22-06: submeter com erros leva o foco ao primeiro campo a corrigir.
    it('submeter com erros põe o foco no primeiro campo inválido', async () => {
      const { harness, raiz } = await abrir();
      submeter(raiz);
      harness.detectChanges();
      expect(document.activeElement?.id).toBe('origem');
      // RC28-05: com o formulário vazio, nenhum dos cinco erros é um alerta; o erro da origem é
      // lido com o campo focado.
      expect(alertasDeCampo(raiz)).toBe(0);
      expect(descricaoDoFoco()).toContain('Indica a origem.');
      preencher(raiz, 'origem', 'Porto');
      submeter(raiz);
      harness.detectChanges();
      expect(document.activeElement?.id).toBe('destino');
    });

    // RC22-16 (RF-F002-03): 8 é o máximo e é aceite.
    it('aceita 8 lugares e envia-os', async () => {
      const { harness, raiz } = await abrir();
      preencherValido(raiz);
      preencher(raiz, 'lugares', '8');
      submeter(raiz);
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('O máximo é 8 lugares.');
      const pedido = http.expectOne(urlViagens);
      expect(pedido.request.body.lugares).toBe(8);
      pedido.flush({ id, distanciaKm: null, duracaoMinutos: null });
      await harness.fixture.whenStable();
      http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
    });

    it('rejeita origem e destino iguais, data passada e lugares fora de 1 a 8', async () => {
      const { harness, raiz } = await abrir();
      preencherValido(raiz);
      preencher(raiz, 'destino', ' PORTO');
      preencher(raiz, 'data', '2020-01-01');
      preencher(raiz, 'lugares', '9');
      submeter(raiz);
      harness.detectChanges();
      expect(raiz.textContent).toContain('A origem e o destino não podem ser o mesmo local.');
      expect(raiz.textContent).toContain('posteriores ao momento atual');
      expect(raiz.textContent).toContain('O máximo é 8 lugares.');
      preencher(raiz, 'lugares', '0');
      harness.detectChanges();
      expect(raiz.textContent).toContain('Indica pelo menos 1 lugar.');
      preencher(raiz, 'lugares', '1.5');
      harness.detectChanges();
      expect(raiz.textContent).toContain('Indica um número inteiro de lugares.');
    });

    it('revalida o destino quando a origem muda', async () => {
      const { harness, raiz } = await abrir();
      preencher(raiz, 'destino', 'Porto');
      preencher(raiz, 'origem', 'Porto');
      harness.detectChanges();
      expect(raiz.textContent).toContain('mesmo local');
      preencher(raiz, 'origem', 'Braga');
      harness.detectChanges();
      expect(raiz.textContent).not.toContain('mesmo local');
    });

    it('mostra a mensagem do serviço de mapas e mantém os dados (RF-F002-17)', async () => {
      const { harness, raiz } = await abrir();
      preencherValido(raiz);
      submeter(raiz);
      recusar(urlViagens, 503, 'Serviço de mapas não configurado.');
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain(
        'Serviço de mapas não configurado.',
      );
      expect(raiz.querySelector<HTMLInputElement>('#origem')?.value).toBe('  Porto ');
      expect(TestBed.inject(Router).url).toBe('/viagens/nova');
      expect(ui.mensagem()).toBeNull();
    });
  });

  describe('gestão', () => {
    async function abrir(viagem = detalhes(), url = `/viagens/${id}/editar`) {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(url);
      harness.detectChanges();
      http.expectOne(urlViagem).flush(viagem);
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      return { harness, raiz: harness.routeNativeElement as HTMLElement };
    }

    it('apresenta o estado, os lugares e a rota, com o formulário preenchido', async () => {
      const { raiz } = await abrir();
      expect(raiz.textContent).toContain('Ativa');
      expect(raiz.textContent).toContain('3 de 4');
      expect(raiz.textContent).toContain('52,4 km');
      expect(raiz.querySelector<HTMLInputElement>('#origem')?.value).toBe('Porto');
      expect(raiz.querySelector<HTMLInputElement>('#lugares')?.value).toBe('4');
      expect(raiz.querySelector<HTMLInputElement>('#data')?.value).toBe(
        paraCamposPortugal(futuro).data,
      );
      expect(raiz.textContent?.toLowerCase()).not.toContain('eliminar');
    });

    it('guarda as alterações e volta a ler os dados da API', async () => {
      const { harness, raiz } = await abrir();
      preencher(raiz, 'lugares', '5');
      botao(raiz, 'Guardar alterações')!.click();
      const pedido = http.expectOne(urlViagem);
      expect(pedido.request.method).toBe('PUT');
      expect(pedido.request.body.lugares).toBe(5);
      expect(pedido.request.body.partidaEm).toBe(
        paraPartidaUtc(paraCamposPortugal(futuro).data, paraCamposPortugal(futuro).hora),
      );
      pedido.flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne(urlViagem).flush(detalhes({ lugaresOferecidos: 5, lugaresDisponiveis: 4 }));
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(ui.mensagem()?.texto).toBe('Viagem atualizada.');
      expect(raiz.textContent).toContain('4 de 5');
      expect(document.activeElement?.id).toBe('titulo-viagem');
    });

    it('não deixa oferecer menos lugares do que os ocupados (RF-F002-08)', async () => {
      const { harness, raiz } = await abrir(detalhes({ lugaresDisponiveis: 1 }));
      expect(raiz.textContent).toContain('De 3 a 8.');
      preencher(raiz, 'lugares', '2');
      botao(raiz, 'Guardar alterações')!.click();
      harness.detectChanges();
      expect(raiz.textContent).toContain('Já tens 3 lugares ocupados');
    });

    it('um erro de validação da API mantém o formulário e os dados', async () => {
      const { harness, raiz } = await abrir();
      preencher(raiz, 'origem', 'Braga');
      botao(raiz, 'Guardar alterações')!.click();
      recusar(urlViagem, 422, 'Origem ou destino não encontrado.');
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('não encontrado');
      expect(raiz.querySelector<HTMLInputElement>('#origem')?.value).toBe('Braga');
    });

    it('um conflito atualiza a viagem e mantém a mensagem', async () => {
      const { harness, raiz } = await abrir();
      botao(raiz, 'Guardar alterações')!.click();
      recusar(urlViagem, 409, 'A viagem já partiu ou já não está ativa: não pode ser alterada.');
      http.expectOne(urlViagem).flush(detalhes({ estado: 'Concluida' }));
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.textContent).toContain('Concluída');
      expect(raiz.textContent).toContain(
        'A viagem já partiu ou já não está ativa: não pode ser alterada.',
      );
      expect(raiz.querySelector('form')).toBeNull();
    });

    it('não deixa alterar uma viagem que já partiu, mas deixa indisponibilizar', async () => {
      const { raiz } = await abrir(detalhes({ partidaEm: passado }));
      expect(raiz.textContent).toContain('já não pode ser alterada');
      expect(raiz.querySelector('form')).toBeNull();
      expect(botao(raiz, 'Indisponibilizar')).toBeDefined();
    });

    it('sem ações numa viagem indisponibilizada; mostra os lugares', async () => {
      const { raiz } = await abrir(detalhes({ estado: 'Indisponibilizada' }));
      expect(raiz.textContent).toContain('Indisponibilizada');
      expect(raiz.textContent).toContain('3 de 4');
      expect(raiz.querySelector('form')).toBeNull();
      expect(botao(raiz, 'Indisponibilizar')).toBeUndefined();
    });

    it('omite a rota quando a API não a tem', async () => {
      const { raiz } = await abrir(detalhes({ distanciaKm: null, duracaoMinutos: null }));
      expect(raiz.textContent).not.toContain('Rota');
    });

    it('pede confirmação, avisa dos cancelamentos e indisponibiliza', async () => {
      const { harness, raiz } = await abrir();
      botao(raiz, 'Indisponibilizar')!.click();
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(raiz.textContent).toContain('serão cancelados');
      expect(document.activeElement?.id).toBe('manter-viagem');
      botao(raiz, 'Sim, indisponibilizar')!.click();
      const pedido = http.expectOne(`${urlViagem}/indisponibilizar`);
      expect(pedido.request.method).toBe('POST');
      pedido.flush(null, { status: 204, statusText: 'No Content' });
      http.expectOne(urlViagem).flush(detalhes({ estado: 'Indisponibilizada' }));
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(ui.mensagem()?.texto).toBe('Viagem indisponibilizada.');
      expect(raiz.textContent).toContain('Indisponibilizada');
    });

    it('permite desistir da indisponibilização', async () => {
      const { harness, raiz } = await abrir();
      botao(raiz, 'Indisponibilizar')!.click();
      harness.detectChanges();
      botao(raiz, 'Não')!.click();
      harness.detectChanges();
      await harness.fixture.whenStable();
      expect(document.activeElement?.id).toBe('indisponibilizar-viagem');
      expect(raiz.textContent).not.toContain('serão cancelados');
    });

    it('mostra a falha da indisponibilização junto do botão', async () => {
      const { harness, raiz } = await abrir();
      botao(raiz, 'Indisponibilizar')!.click();
      harness.detectChanges();
      botao(raiz, 'Sim, indisponibilizar')!.click();
      recusar(`${urlViagem}/indisponibilizar`, 500, 'x');
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.querySelector('.zona-indisponibilizar [role=alert]')?.textContent).toContain(
        'erro no servidor',
      );
    });

    it('uma viagem que já não está ativa atualiza o estado e explica porquê', async () => {
      const { harness, raiz } = await abrir();
      botao(raiz, 'Indisponibilizar')!.click();
      harness.detectChanges();
      botao(raiz, 'Sim, indisponibilizar')!.click();
      recusar(`${urlViagem}/indisponibilizar`, 409, 'A viagem já não está ativa.');
      http.expectOne(urlViagem).flush(detalhes({ estado: 'Indisponibilizada' }));
      harness.detectChanges();
      await harness.fixture.whenStable();
      harness.detectChanges();
      expect(raiz.textContent).toContain('A viagem já não está ativa.');
    });

    it('recusa a viagem de outro condutor sem mostrar ações', async () => {
      const { raiz } = await abrir(detalhes({ condutorId: 'outra-pessoa' }));
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Só o condutor');
      expect(raiz.querySelector('form')).toBeNull();
      expect(botao(raiz, 'Tentar novamente')).toBeUndefined();
    });

    it('um identificador mal formado não chama a API', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/viagens/a%20b/editar');
      harness.detectChanges();
      const raiz = harness.routeNativeElement as HTMLElement;
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Viagem não encontrada.');
    });

    // RC22-09: sair com alterações por guardar pede confirmação.
    describe('alterações por guardar', () => {
      it('sem alterações sai sem perguntar', async () => {
        await abrir();
        const confirmar = spyOn(window, 'confirm');
        expect(await TestBed.inject(Router).navigateByUrl('/viagens')).toBeTrue();
        expect(confirmar).not.toHaveBeenCalled();
        http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
      });

      it('com alterações pergunta; «Cancelar» fica, «OK» sai', async () => {
        const { raiz } = await abrir();
        preencher(raiz, 'lugares', '2');
        const confirmar = spyOn(window, 'confirm').and.returnValue(false);
        const router = TestBed.inject(Router);
        expect(await router.navigateByUrl('/viagens')).toBeFalse();
        expect(confirmar).toHaveBeenCalledWith(
          'Tens alterações por guardar. Queres sair sem guardar?',
        );
        expect(router.url).toBe(`/viagens/${id}/editar`);
        confirmar.and.returnValue(true);
        expect(await router.navigateByUrl('/viagens')).toBeTrue();
        http.expectOne(pedidoMinhas).flush(paginaMinhas([]));
      });
    });

    describe('conclusão manual (UC-F002-05, A1; RF-F004-19)', () => {
      const urlConcluir = `${urlViagem}/concluir`;

      // RC22-07: o foco vai para o «Não» e volta ao botão se o condutor desistir.
      it('põe o foco no «Não», avisa dos pendentes e devolve o foco ao desistir', async () => {
        const { harness, raiz } = await abrir(detalhes({ partidaEm: passado }));
        botao(raiz, 'Concluir viagem')!.click();
        harness.detectChanges();
        await harness.fixture.whenStable();
        expect(document.activeElement?.id).toBe('manter-por-concluir');
        expect(raiz.textContent).toContain('os pedidos pendentes são cancelados');
        (document.getElementById('manter-por-concluir') as HTMLButtonElement).click();
        harness.detectChanges();
        await harness.fixture.whenStable();
        expect(document.activeElement?.id).toBe('concluir-viagem');
      });

      it('só aparece numa viagem ativa que já partiu', async () => {
        const { raiz } = await abrir();
        expect(botao(raiz, 'Concluir viagem')).toBeUndefined();
      });

      it('pede confirmação, envia sem corpo e volta a ler a viagem', async () => {
        const { harness, raiz } = await abrir(detalhes({ partidaEm: passado }));
        botao(raiz, 'Concluir viagem')!.click();
        harness.detectChanges();
        botao(raiz, 'Sim, concluir')!.click();
        const pedido = http.expectOne(urlConcluir);
        expect(pedido.request.method).toBe('POST');
        expect(pedido.request.body).toBeNull();
        pedido.flush(null, { status: 204, statusText: 'No Content' });
        http.expectOne(urlViagem).flush(detalhes({ partidaEm: passado, estado: 'Concluida' }));
        harness.detectChanges();
        await harness.fixture.whenStable();
        harness.detectChanges();
        expect(ui.mensagem()?.texto).toBe('Viagem concluída.');
        expect(raiz.textContent).toContain('Concluída');
        expect(botao(raiz, 'Concluir viagem')).toBeUndefined();
      });

      it('um 409 mostra a mensagem da API junto do estado atualizado', async () => {
        const { harness, raiz } = await abrir(detalhes({ partidaEm: passado }));
        botao(raiz, 'Concluir viagem')!.click();
        harness.detectChanges();
        botao(raiz, 'Sim, concluir')!.click();
        const mensagem =
          'A viagem só pode ser concluída depois da partida e enquanto estiver ativa.';
        recusar(urlConcluir, 409, mensagem);
        http
          .expectOne(urlViagem)
          .flush(detalhes({ partidaEm: passado, estado: 'Indisponibilizada' }));
        harness.detectChanges();
        await harness.fixture.whenStable();
        harness.detectChanges();
        expect(raiz.textContent).toContain(mensagem);
      });
    });

    describe('pré-visualização da nova rota', () => {
      const urlSimular = `${urlViagem}/simular-alteracao`;
      const rotaSimulada = {
        viagemId: id,
        participacoesAceites: 1,
        pontosOrdenados: [
          { ordem: 0, tipo: 'Origem', local: 'Braga', latitude: 41.55, longitude: -8.42 },
          {
            ordem: 1,
            tipo: 'DestinoViagem',
            local: 'Felgueiras',
            latitude: 41.36,
            longitude: -8.2,
          },
        ],
        segmentos: [{ deOrdem: 0, ateOrdem: 1, distanciaKm: 61.2, duracaoMinutos: 70 }],
        distanciaTotalKm: 61.2,
        duracaoTotalMinutos: 70,
        estimativaCusto: {
          distanciaKm: 61.2,
          precoPorKm: 0.2,
          passageirosAceites: 1,
          totalParticipantes: 2,
          custoTotalEstimado: 12.24,
          custoPorParticipante: 6.12,
          moeda: 'EUR',
          indicativo: true,
        },
        geometria: [
          [41.55, -8.42],
          [41.36, -8.2],
        ],
        geometriaAproximada: false,
      };

      it('só simula por clique, envia só os locais e mostra a rota por guardar', async () => {
        const { harness, raiz } = await abrir();
        // Escrever não chama os mapas: o afterEach confirma que não há pedidos a mais.
        preencher(raiz, 'origem', ' Braga ');
        harness.detectChanges();
        botao(raiz, 'Ver nova rota')!.click();
        const pedido = http.expectOne(urlSimular);
        expect(pedido.request.method).toBe('POST');
        expect(pedido.request.body).toEqual({ origem: 'Braga', destino: 'Felgueiras' });
        pedido.flush(rotaSimulada);
        harness.detectChanges();
        expect(raiz.textContent).toContain('Nova rota (por guardar)');
        expect(raiz.textContent).toContain('61,2 km');
        expect(raiz.textContent).toContain('6,12');
        const pontos = raiz.querySelector('app-pontos-rota')?.textContent;
        expect(pontos).toContain('Braga');
        expect(pontos).toContain('Partida');
      });

      it('mudar um local apaga a pré-visualização', async () => {
        const { harness, raiz } = await abrir();
        botao(raiz, 'Ver nova rota')!.click();
        http.expectOne(urlSimular).flush(rotaSimulada);
        harness.detectChanges();
        preencher(raiz, 'destino', 'Amarante');
        harness.detectChanges();
        expect(raiz.textContent).not.toContain('por guardar');
      });

      it('mudar um local durante o cálculo descarta a resposta antiga', async () => {
        const { harness, raiz } = await abrir();
        botao(raiz, 'Ver nova rota')!.click();
        const pedido = http.expectOne(urlSimular);
        preencher(raiz, 'origem', 'Guimarães');
        harness.detectChanges();
        // A rota pedida já não corresponde aos locais escritos: o pedido é cancelado.
        expect(pedido.cancelled).toBeTrue();
        expect(raiz.textContent).not.toContain('por guardar');
        expect(botao(raiz, 'Ver nova rota')!.disabled).toBeFalse();
      });

      it('uma falha dos mapas fica junto da pré-visualização, sem aviso global', async () => {
        const { harness, raiz } = await abrir();
        botao(raiz, 'Ver nova rota')!.click();
        recusar(urlSimular, 502, 'Serviço de mapas indisponível.');
        harness.detectChanges();
        expect(raiz.querySelector('[role=alert]')?.textContent).toContain(
          'Serviço de mapas indisponível.',
        );
        expect(ui.mensagem()).toBeNull();
        expect(raiz.querySelector('form')).not.toBeNull();
      });

      it('com a origem vazia mostra o erro e não pede nada', async () => {
        const { harness, raiz } = await abrir();
        preencher(raiz, 'origem', '');
        botao(raiz, 'Ver nova rota')!.click();
        harness.detectChanges();
        expect(raiz.textContent).toContain('Indica a origem.');
      });

      it('mudar só a hora guarda sem simular, com o corpo completo', async () => {
        const { raiz } = await abrir();
        preencher(raiz, 'hora', '23:30');
        botao(raiz, 'Guardar alterações')!.click();
        const pedido = http.expectOne(urlViagem);
        expect(pedido.request.body).toEqual({
          origem: 'Porto',
          destino: 'Felgueiras',
          partidaEm: paraPartidaUtc(paraCamposPortugal(futuro).data, '23:30'),
          lugares: 4,
        });
        pedido.flush(null, { status: 204, statusText: 'No Content' });
        http.expectOne(urlViagem).flush(detalhes());
      });
    });

    it('404 não oferece repetir; outros erros sim', async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(`/viagens/${id}/editar`);
      harness.detectChanges();
      const raiz = harness.routeNativeElement as HTMLElement;
      recusar(urlViagem, 500, 'x');
      harness.detectChanges();
      expect(botao(raiz, 'Tentar novamente')).toBeDefined();
      botao(raiz, 'Tentar novamente')!.click();
      recusar(urlViagem, 404, 'Viagem não encontrada.');
      harness.detectChanges();
      expect(raiz.querySelector('[role=alert]')?.textContent).toContain('Viagem não encontrada.');
      expect(botao(raiz, 'Tentar novamente')).toBeUndefined();
    });
  });
});
