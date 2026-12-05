
using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Text.Encodings.Web;
using System.Text.Json;
using CampusCarpool.Domain.Entities;
using CampusCarpool.Domain.Enums;
using CampusCarpool.Infrastructure.Persistence;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Logging;
using Microsoft.Extensions.Options;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>Avaliações por HTTP (IT-034, IT-035): criação, duplicado, elegibilidade e valor inválido.</summary>
/// <remarks>
/// Usa <c>WebApplicationFactory&lt;Program&gt;</c> com a BD trocada por SQLite e o JwtBearer trocado por um esquema de teste (<c>TestAuthHandler</c>, utilizador no cabeçalho <c>X-Test-User-Id</c>): o pipeline HTTP corre, mas a validação real dos tokens não.
/// </remarks>
public sealed class AvaliacoesHttpIntegrationTests
{
    private sealed class TestAuthHandler(
        IOptionsMonitor<AuthenticationSchemeOptions> options,
        ILoggerFactory logger,
        UrlEncoder encoder)
        : AuthenticationHandler<AuthenticationSchemeOptions>(
            options, logger, encoder)
    {
        protected override Task<AuthenticateResult> HandleAuthenticateAsync()
        {
            if (Request.Headers.Authorization.ToString() != "Bearer teste")
                return Task.FromResult(AuthenticateResult.NoResult());

            var id = Request.Headers["X-Test-User-Id"].ToString();

            if (!Guid.TryParse(id, out var utilizadorId))
                return Task.FromResult(
                    AuthenticateResult.Fail("Identificador invalido"));

            var claims = new[]
            {
                new Claim(ClaimTypes.NameIdentifier, utilizadorId.ToString())
            };

            var principal = new ClaimsPrincipal(
                new ClaimsIdentity(claims, Scheme.Name));

            return Task.FromResult(AuthenticateResult.Success(
                new AuthenticationTicket(principal, Scheme.Name)));
        }
    }

    private sealed class ApiFactory : WebApplicationFactory<Program>
    {
        private readonly SqliteConnection connection =
            new("Data Source=:memory:");

        public ApiFactory()
        {
            connection.Open();
        }

        protected override void ConfigureWebHost(IWebHostBuilder builder)
        {
            builder.UseSetting(
                "ConnectionStrings:DefaultConnection",
                "Server=(local);Database=CampusCarpool_Tests;");

            builder.UseSetting(
                "Jwt:Key",
                "CHAVE_DE_TESTES_I054_COM_MAIS_DE_32_BYTES_12345");

            builder.ConfigureServices(services =>
            {
                services.RemoveAll<DbContextOptions<CampusCarpoolDbContext>>();
                services.RemoveAll<IDbContextOptionsConfiguration<CampusCarpoolDbContext>>();

                services.AddDbContext<CampusCarpoolDbContext>(
                    options => options.UseBaseDeTeste(connection));

                services.AddAuthentication(options =>
                {
                    options.DefaultAuthenticateScheme = "Test";
                    options.DefaultChallengeScheme = "Test";
                })
                .AddScheme<AuthenticationSchemeOptions, TestAuthHandler>(
                    "Test", _ => { });

                using var provider = services.BuildServiceProvider();
                using var scope = provider.CreateScope();

                scope.ServiceProvider
                    .GetRequiredService<CampusCarpoolDbContext>()
                    .Database.CriarEsquemaDeTeste();
            });
        }

        protected override void Dispose(bool disposing)
        {
            base.Dispose(disposing);

            if (disposing)
                connection.Dispose();
        }
    }

    private static void Autenticar(HttpClient client, Guid utilizadorId)
    {
        client.DefaultRequestHeaders.Authorization =
            new AuthenticationHeaderValue("Bearer", "teste");

        client.DefaultRequestHeaders.Remove("X-Test-User-Id");
        client.DefaultRequestHeaders.Add(
            "X-Test-User-Id", utilizadorId.ToString());
    }

    private static async Task<(Guid viagemId, Guid avaliadorId, Guid avaliadoId)>
        PrepararViagemAsync(ApiFactory factory, bool participacaoAceite = true)
    {
        using var scope = factory.Services.CreateScope();

        var db = scope.ServiceProvider
            .GetRequiredService<CampusCarpoolDbContext>();

        var condutor = new Utilizador
        {
            Nome = "Condutor",
            Email = "condutor.avaliacoes@estg.ipp.pt",
            EmailConfirmado = true
        };

        var passageiro = new Utilizador
        {
            Nome = "Passageiro",
            Email = "passageiro.avaliacoes@estg.ipp.pt",
            EmailConfirmado = true
        };

        db.Utilizadores.AddRange(condutor, passageiro);

        var viagem = new Viagem
        {
            DestinoLatitude = 41.55m,
            CondutorId = condutor.Id,
            Origem = "Porto",
            Destino = "Braga",
            PartidaEm = DateTime.UtcNow.AddDays(-2),
            Estado = EstadoViagem.Concluida,
            LugaresOferecidos = 3,
            LugaresDisponiveis = 2
        };

        db.Viagens.Add(viagem);

        db.Participacoes.Add(new Participacao
        {
            Destino = viagem.Destino,
            DestinoLatitude = viagem.DestinoLatitude,
            DestinoLongitude = viagem.DestinoLongitude,
            ViagemId = viagem.Id,
            PassageiroId = passageiro.Id,
            AceiteEm = participacaoAceite ? DateTime.UtcNow : null,
            Estado = participacaoAceite
                ? EstadoParticipacao.Aceite
                : EstadoParticipacao.Pendente
        });

        await db.SaveChangesAsync();

        return (viagem.Id, passageiro.Id, condutor.Id);
    }

    [Fact]
    public async Task IT034_AvaliacaoValida_Devolve201EPersiste()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(factory);
        Autenticar(client, dados.avaliadorId);

        var response = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes",
            new
            {
                ViagemId = dados.viagemId,
                AvaliadoId = dados.avaliadoId,
                Classificacao = 5
            });

        Assert.Equal(HttpStatusCode.Created, response.StatusCode);

        using var scope = factory.Services.CreateScope();
        var db = scope.ServiceProvider
            .GetRequiredService<CampusCarpoolDbContext>();

        var avaliacao = await db.Avaliacoes.SingleAsync();

        Assert.Equal(dados.viagemId, avaliacao.ViagemId);
        Assert.Equal(dados.avaliadorId, avaliacao.AvaliadorId);
        Assert.Equal(dados.avaliadoId, avaliacao.AvaliadoId);
        Assert.Equal(5, avaliacao.Classificacao);
    }

    [Fact]
    public async Task IT035_AvaliacaoDuplicada_Devolve409()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(factory);
        Autenticar(client, dados.avaliadorId);

        var pedido = new
        {
            ViagemId = dados.viagemId,
            AvaliadoId = dados.avaliadoId,
            Classificacao = 4
        };

        var primeira = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes", pedido);

        var segunda = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes", pedido);

        Assert.Equal(HttpStatusCode.Created, primeira.StatusCode);
        await RespostasDeErro.AssertErroAsync(segunda, HttpStatusCode.Conflict, "Já existe uma avaliação deste utilizador. Pode alterar a avaliação existente.");

        using var scope = factory.Services.CreateScope();
        var db = scope.ServiceProvider
            .GetRequiredService<CampusCarpoolDbContext>();

        Assert.Equal(1, await db.Avaliacoes.CountAsync());
    }

    [Fact]
    public async Task IT035_ParticipacaoNaoAceite_Devolve409()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(
            factory, participacaoAceite: false);

        Autenticar(client, dados.avaliadorId);

        var response = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes",
            new
            {
                ViagemId = dados.viagemId,
                AvaliadoId = dados.avaliadoId,
                Classificacao = 5
            });

        await RespostasDeErro.AssertErroAsync(response, HttpStatusCode.Conflict, "Ambos os utilizadores devem ter participado na viagem concluída com participação aceite.");

        using var scope = factory.Services.CreateScope();
        var db = scope.ServiceProvider
            .GetRequiredService<CampusCarpoolDbContext>();

        Assert.Empty(await db.Avaliacoes.ToListAsync());
    }

    [Fact]
    public async Task IT035_ClassificacaoInvalida_Devolve400()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(factory);
        Autenticar(client, dados.avaliadorId);

        var response = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes",
            new
            {
                ViagemId = dados.viagemId,
                AvaliadoId = dados.avaliadoId,
                Classificacao = 6
            });

        await RespostasDeErro.AssertErroAsync(response, HttpStatusCode.BadRequest, "A classificação deve ser um número inteiro entre 1 e 5.");

        using var scope = factory.Services.CreateScope();
        var db = scope.ServiceProvider
            .GetRequiredService<CampusCarpoolDbContext>();

        Assert.Equal(0, await db.Avaliacoes.CountAsync());
    }

    [Fact]
    public async Task IT035_SemAutenticacao_Devolve401()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var response = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes",
            new
            {
                ViagemId = Guid.NewGuid(),
                AvaliadoId = Guid.NewGuid(),
                Classificacao = 5
            });

        Assert.Equal(HttpStatusCode.Unauthorized, response.StatusCode);
    }
    /// <summary>
    /// DEF-BE-041: o autor lê a avaliação que deu (para o ecrã de alteração); sem avaliação dá 404 com <c>erro</c>.
    /// </summary>
    [Fact]
    public async Task BE14_ObterMinha_DevolveValorDadoOu404()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(factory);
        Autenticar(client, dados.avaliadorId);

        // Antes de avaliar: ainda não há avaliação deste autor.
        var antes = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{dados.avaliadoId}/minha");
        await RespostasDeErro.AssertErroAsync(antes, HttpStatusCode.NotFound, "Não existe uma avaliação sua para este utilizador.");

        var criada = await client.PostAsJsonAsync(
            "/api/v1/avaliacoes",
            new { ViagemId = dados.viagemId, AvaliadoId = dados.avaliadoId, Classificacao = 4 });
        Assert.Equal(HttpStatusCode.Created, criada.StatusCode);

        var depois = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{dados.avaliadoId}/minha");
        Assert.Equal(HttpStatusCode.OK, depois.StatusCode);

        using var corpo = JsonDocument.Parse(await depois.Content.ReadAsStringAsync());
        Assert.Equal(4, corpo.RootElement.GetProperty("classificacao").GetInt32());
        Assert.True(corpo.RootElement.TryGetProperty("data", out _));

        // O avaliado não lê a avaliação que recebeu por esta rota: para ele não há avaliação «sua» ao autor.
        Autenticar(client, dados.avaliadoId);
        var doOutro = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{dados.avaliadorId}/minha");
        await RespostasDeErro.AssertErroAsync(doOutro, HttpStatusCode.NotFound, "Não existe uma avaliação sua para este utilizador.");
    }

    /// <summary>As avaliações de uma conta por confirmar não são públicas (404 com <c>erro</c>, como o perfil).</summary>
    [Fact]
    public async Task BE14_ConsultarContaPorConfirmar_Devolve404()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        var dados = await PrepararViagemAsync(factory);
        var porConfirmar = new Utilizador { Nome = "Por confirmar", Email = "por.confirmar.avaliacoes@estg.ipp.pt" };

        using (var scope = factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CampusCarpoolDbContext>();
            db.Utilizadores.Add(porConfirmar);
            await db.SaveChangesAsync();
        }

        Autenticar(client, dados.avaliadorId);

        var resposta = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{porConfirmar.Id}");
        await RespostasDeErro.AssertErroAsync(resposta, HttpStatusCode.NotFound, "Utilizador não encontrado.");

        // Uma conta confirmada sem avaliações continua a dar 200 com total 0 e média nula.
        var confirmada = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{dados.avaliadoId}");
        Assert.Equal(HttpStatusCode.OK, confirmada.StatusCode);
        using var corpo = JsonDocument.Parse(await confirmada.Content.ReadAsStringAsync());
        Assert.Equal(0, corpo.RootElement.GetProperty("totalAvaliacoes").GetInt32());
        Assert.Equal(JsonValueKind.Null, corpo.RootElement.GetProperty("classificacaoMedia").ValueKind);
    }

    /// <summary>
    /// RC27-D1: <c>GET /avaliacoes/utilizadores/{id}/viagem-comum</c> devolve só <c>{ viagemId }</c> da viagem concluída
    /// mais recente em comum, com a regra P-16 (condutor e passageiro, ou dois passageiros aceites); um pedido pendente,
    /// uma viagem ainda ativa e o próprio dão 404 com <c>erro</c>.
    /// </summary>
    [Fact]
    public async Task I112_144_ViagemComum_DevolveAViagemMaisRecente_E404SemViagemConcluidaEmComum()
    {
        using var factory = new ApiFactory();
        using var client = factory.CreateClient();

        // Viagem 1 (há 2 dias): condutor e passageiro aceite (do PrepararViagemAsync).
        var (viagemAntiga, passageiroId, condutorId) = await PrepararViagemAsync(factory);
        var outroAceite = new Utilizador { Nome = "Outro aceite", Email = "outro.aceite.comum@estg.ipp.pt", EmailConfirmado = true };
        var pendente = new Utilizador { Nome = "Pendente", Email = "pendente.comum@estg.ipp.pt", EmailConfirmado = true };
        var daViagemAtiva = new Utilizador { Nome = "Ativa", Email = "ativa.comum@estg.ipp.pt", EmailConfirmado = true };
        Guid viagemRecente;

        using (var scope = factory.Services.CreateScope())
        {
            var db = scope.ServiceProvider.GetRequiredService<CampusCarpoolDbContext>();
            db.Utilizadores.AddRange(outroAceite, pendente, daViagemAtiva);

            // Viagem 2 (há 1 dia), concluída com o mesmo condutor e o mesmo passageiro: é esta que se devolve.
            var recente = NovaViagem(condutorId, EstadoViagem.Concluida, DateTime.UtcNow.AddDays(-1));
            var ativa = NovaViagem(condutorId, EstadoViagem.Ativa, DateTime.UtcNow.AddDays(1));
            db.Viagens.AddRange(recente, ativa);
            db.Participacoes.AddRange(
                NovaParticipacao(recente, passageiroId, EstadoParticipacao.Aceite),
                NovaParticipacao(await db.Viagens.SingleAsync(v => v.Id == viagemAntiga), outroAceite.Id, EstadoParticipacao.Aceite),
                NovaParticipacao(await db.Viagens.SingleAsync(v => v.Id == viagemAntiga), pendente.Id, EstadoParticipacao.Pendente),
                NovaParticipacao(ativa, daViagemAtiva.Id, EstadoParticipacao.Aceite));
            await db.SaveChangesAsync();
            viagemRecente = recente.Id;
        }

        Autenticar(client, passageiroId);

        // Passageiro e condutor: a viagem concluída mais recente, e só o campo viagemId.
        var resposta = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{condutorId}/viagem-comum");
        Assert.Equal(HttpStatusCode.OK, resposta.StatusCode);
        using (var corpo = JsonDocument.Parse(await resposta.Content.ReadAsStringAsync()))
        {
            Assert.Equal(["viagemId"], corpo.RootElement.EnumerateObject().Select(p => p.Name).ToArray());
            Assert.Equal(viagemRecente, corpo.RootElement.GetProperty("viagemId").GetGuid());
        }

        // Dois passageiros aceites na mesma viagem concluída também viajaram juntos (P-16).
        var doisPassageiros = await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{outroAceite.Id}/viagem-comum");
        Assert.Equal(HttpStatusCode.OK, doisPassageiros.StatusCode);

        // Pedido pendente, viagem ainda ativa e o próprio: 404 com a mensagem.
        await RespostasDeErro.AssertErroAsync(
            await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{pendente.Id}/viagem-comum"),
            HttpStatusCode.NotFound, "Não há uma viagem concluída em comum com este utilizador.");
        Autenticar(client, condutorId);
        await RespostasDeErro.AssertErroAsync(
            await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{daViagemAtiva.Id}/viagem-comum"),
            HttpStatusCode.NotFound, "Não há uma viagem concluída em comum com este utilizador.");
        await RespostasDeErro.AssertErroAsync(
            await client.GetAsync($"/api/v1/avaliacoes/utilizadores/{condutorId}/viagem-comum"),
            HttpStatusCode.NotFound, "Utilizador não encontrado.");
    }

    /// <summary>Viagem mínima para os testes da viagem em comum.</summary>
    private static Viagem NovaViagem(Guid condutorId, EstadoViagem estado, DateTime partidaEm) => new()
    {
        DestinoLatitude = 41.55m,
        CondutorId = condutorId,
        Origem = "Porto",
        Destino = "Braga",
        PartidaEm = partidaEm,
        Estado = estado,
        LugaresOferecidos = 3,
        LugaresDisponiveis = 2
    };

    /// <summary>Participação mínima num estado dado (com <c>AceiteEm</c> quando é aceite, como pede a BD).</summary>
    private static Participacao NovaParticipacao(Viagem viagem, Guid passageiroId, EstadoParticipacao estado) => new()
    {
        Destino = viagem.Destino,
        DestinoLatitude = viagem.DestinoLatitude,
        DestinoLongitude = viagem.DestinoLongitude,
        ViagemId = viagem.Id,
        PassageiroId = passageiroId,
        AceiteEm = estado == EstadoParticipacao.Aceite ? DateTime.UtcNow : null,
        Estado = estado
    };
}
