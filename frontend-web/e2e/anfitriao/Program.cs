// Anfitrião dos testes de sistema do frontend web (I087). Só para testes; não faz parte da API entregue.
//
// Arranca duas coisas no mesmo processo:
// 1. A API real (Program.cs da API: JwtBearer, CORS, controllers, hub, erros { erro }) em Kestrel, em
//    http://localhost:5100, a partir da AplicacaoReal dos testes do backend: base de dados SQLite em memória e
//    serviços externos falsos (email, mapas, linha da rota, push). Nenhum pedido sai para a internet.
// 2. Um canal de teste em http://localhost:5199, separado da API pública, com as operações auxiliares da
//    especificação (§4.4): AUX-02, 03, 04, 06, 08, 09 e 14. Serve também os testes de sistema do frontend
//    mobile (I092, frontend-mobile/e2e), que acrescentam a falha da API por conta e o registo das ligações ao
//    tempo real (AUX-13 da especificação mobile).
//
// Diferença declarada face à API publicada: o limitador de pedidos está desligado (especificação §4.4), porque
// cada teste cria as suas contas e a suite passaria os 10 pedidos por minuto do registo e do login.
using System.Threading.RateLimiting;
using AnfitriaoTestes;
using CampusCarpool.Api.Configuration;
using CampusCarpool.Application.Abstractions.Integrations;
using CampusCarpool.Infrastructure.Integrations;
using CampusCarpool.Tests;
using CampusCarpool.Tests.Integration;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.AspNetCore.SignalR;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Options;

const int PortaApi = 5100;
const string EnderecoCanal = "http://localhost:5199";

// Isolamento: mesmo que a máquina tenha chaves reais em variáveis de ambiente, a API de teste não as vê.
// Os serviços que as usariam também são substituídos por falsos, mais abaixo.
string[] chavesExternas =
[
    "Here__ApiKey", "Maps__ApiKey", "Brevo__ApiKey",
    "Firebase__ProjectId", "Firebase__ClientEmail", "Firebase__PrivateKey",
];
foreach (string chave in chavesExternas)
    Environment.SetEnvironmentVariable(chave, null);

// A AplicacaoReal procura a pasta da API (appsettings.json) por esta variável quando não corre dentro do projeto
// de testes do backend. O executável está em e2e/anfitriao/bin/<configuração>/net10.0/.
string pastaApi = Path.GetFullPath(Path.Combine(AppContext.BaseDirectory, "../../../../../../backend/src/CampusCarpool.Api"));
Environment.SetEnvironmentVariable("ASPNETCORE_TEST_CONTENTROOT_CAMPUSCARPOOL_API", pastaApi);

var servicoEmail = new EmailDeTeste();

// Mapas falsos (OpenRouteService simulado, sem rede). A viagem direta demora 2 horas: assim uma viagem com a
// partida recuada uma hora (AUX-06) continua ativa e a conclusão automática não a fecha durante o teste.
// A matriz das simulações fica com 2 minutos por troço, como nos testes do backend.
var mapas = new MapasFalsos { SegundosPorSegmento = 7200, Duracao = (_, _) => 120 };
// AUX-08: entre a API e os mapas falsos fica o interruptor, que os faz falhar só para as contas indicadas.
var falhaDosMapas = new FalhaDosMapas();
// AUX-13 da especificação mobile (TSM-025, 046, 062, 063, 078): a própria API falha para as contas indicadas
// (503 com { erro }, 503 sem corpo ou ligação cortada).
var falhaDaApi = new FalhaDaApi();
// AUX-13 da especificação mobile (TSM-074, e a espera pela ligação no TSM-077): regista os pedidos de bilhete e as
// ligações ao hub.
var registoDoHub = new RegistoDoHub();
var interruptor = new FalhaDosMapas.Interruptor { InnerHandler = mapas };
var configuracaoMapas = new ConfigurationBuilder()
    .AddInMemoryCollection(new Dictionary<string, string?> { ["Maps:ApiKey"] = "chave-ficticia-apenas-para-testes" })
    .Build();

using var api = new AplicacaoReal(servicos =>
{
    // Email: guarda os tokens por destinatário (AUX-02) e pode falhar (AUX-09). A fila direta envia logo,
    // para o teste ler o token a seguir ao registo; tal como o trabalhador real, engole a falha do envio.
    servicos.RemoveAll<IServicoEmail>();
    servicos.AddSingleton<IServicoEmail>(servicoEmail);
    servicos.RemoveAll<IFilaEmails>();
    servicos.AddSingleton<IFilaEmails>(new FilaEmailsDireta(servicoEmail));

    // Serviço de mapas: os mapas falsos, atrás do interruptor do AUX-08, que lê a conta de cada pedido.
    servicos.RemoveAll<IServicoMapasRotas>();
    servicos.AddSingleton<IServicoMapasRotas>(
        new ServicoMapasRotas(new HttpClient(interruptor, disposeHandler: false), configuracaoMapas));
    servicos.AddSingleton<IStartupFilter>(new FalhaDosMapas.Marcador(falhaDosMapas));
    servicos.AddSingleton<IStartupFilter>(falhaDaApi);
    servicos.AddSingleton<IStartupFilter>(registoDoHub);
    servicos.Configure<HubOptions>(opcoes => opcoes.AddFilter(registoDoHub));

    // Linha da rota no mapa: em vez da HERE, uma linha falsa que passa pelos pontos de cada viagem (nunca uma reta).
    servicos.RemoveAll<IServicoGeometriaRotas>();
    servicos.AddSingleton<IServicoGeometriaRotas>(new LinhaPelosPontos());

    // Push: não envia nada (a fila de push já é falsa na AplicacaoReal).
    servicos.RemoveAll<IServicoPush>();
    servicos.AddSingleton<IServicoPush>(new ServicoPushFalso());

    // Limitador desligado só aqui: retira a configuração da API (limite global e política da autenticação) e
    // volta a declarar a política da autenticação, que os controllers referem pelo nome, sem limite.
    servicos.RemoveAll<IConfigureOptions<RateLimiterOptions>>();
    servicos.AddRateLimiter(opcoes =>
        opcoes.AddPolicy(LimitesPedidos.Autenticacao, _ => RateLimitPartition.GetNoLimiter("sem-limite")));
});

api.UseKestrel(PortaApi);
api.StartServer();

// Canal de teste: só em localhost, numa porta própria, nunca no endereço da API.
var construtor = WebApplication.CreateBuilder();
construtor.WebHost.UseUrls(EnderecoCanal);
construtor.Logging.SetMinimumLevel(LogLevel.Warning);
var canal = construtor.Build();

// Pronto: o Playwright espera por esta resposta antes de começar.
canal.MapGet("/estado", () => Results.Ok(new { pronto = true }));

// AUX-02: tokens de confirmação enviados para um email (o último é o mais recente).
canal.MapGet("/tokens", (string email) => Results.Ok(new { tokens = servicoEmail.TokensDe(email) }));

// AUX-14: identificador de uma conta pelo email, mesmo por confirmar (preparação de ST-WEB-F005-03, caso A).
canal.MapGet("/contas/id", (string email) =>
    OperacoesAuxiliares.IdDaConta(api, email) is Guid id ? Results.Ok(new { id }) : Results.NotFound());

// AUX-03: a ligação de confirmação expira (recua 25 horas).
canal.MapPost("/ligacoes/expirar", (string email) =>
    OperacoesAuxiliares.RecuarLigacoes(api, email, TimeSpan.FromHours(25)) > 0 ? Results.NoContent() : Results.NotFound());

// AUX-04: passa o limite de um reenvio por minuto (recua 2 minutos).
canal.MapPost("/ligacoes/recuar-reenvio", (string email) =>
    OperacoesAuxiliares.RecuarLigacoes(api, email, TimeSpan.FromMinutes(2)) > 0 ? Results.NoContent() : Results.NotFound());

// AUX-06: a partida da viagem passa para uma hora antes de agora.
canal.MapPost("/viagens/{id:guid}/recuar-partida", (Guid id) =>
    OperacoesAuxiliares.RecuarPartida(api, id) ? Results.NoContent() : Results.NotFound());

// AUX-08: liga ou desliga a falha do serviço de mapas nos pedidos feitos com a sessão de uma conta.
canal.MapPost("/mapas/falha", (Guid utilizador, bool ativa) =>
{
    falhaDosMapas.Definir(utilizador, ativa);
    return Results.NoContent();
});

// AUX-13 da especificação mobile (TSM-025, TSM-062, TSM-063): liga ou desliga a falha da API nos pedidos de uma
// conta. modo: Erro (503 com { erro }, por omissão), SemCorpo (503 sem corpo) ou Ligacao (ligação cortada).
canal.MapPost("/api/falha", (Guid utilizador, bool ativa, FalhaDaApi.Modo? modo) =>
{
    falhaDaApi.Definir(utilizador, ativa, modo ?? FalhaDaApi.Modo.Erro);
    return Results.NoContent();
});

// AUX-13 da especificação mobile (TSM-051, TSM-074): os pedidos de bilhete e as ligações ao hub registados, e a
// limpeza do registo no início de cada teste.
canal.MapGet("/hub/registo", () => Results.Ok(new { pedidos = registoDoHub.Pedidos() }));
canal.MapGet("/hub/ligou", (Guid utilizador) => Results.Ok(new { ligou = registoDoHub.Ligou(utilizador.ToString()) }));
canal.MapPost("/hub/registo/limpar", () =>
{
    registoDoHub.Limpar();
    return Results.NoContent();
});

// AUX-09: liga ou desliga a falha do envio de email para um destinatário.
canal.MapPost("/email/falha", (string email, bool ativa) =>
{
    servicoEmail.DefinirFalha(email, ativa);
    return Results.NoContent();
});

Console.WriteLine($"API de teste em http://localhost:{PortaApi}; canal de teste em {EnderecoCanal}");
await canal.RunAsync();
