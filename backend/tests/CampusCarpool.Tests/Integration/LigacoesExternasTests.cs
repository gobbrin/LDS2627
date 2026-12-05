using System.Security.Claims;
using CampusCarpool.Api.Controllers;
using CampusCarpool.Application.Abstractions.Persistence;
using CampusCarpool.Application.Avaliacoes;
using CampusCarpool.Application.Comum;
using CampusCarpool.Application.Identidade;
using CampusCarpool.Domain.Entities;
using CampusCarpool.Infrastructure.Persistence;
using CampusCarpool.Infrastructure.Repositories;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>Ligações a perfis externos (DEF-BE-005; RF-F001-15, RF-F001-16, RF-F001-20, RF-F001-22, P-27).</summary>
/// <remarks>SQLite em memória; o controller é criado diretamente.</remarks>
public sealed class LigacoesExternasTests : IDisposable
{
    private readonly SqliteConnection ligacao = new("Data Source=:memory:");
    private readonly CampusCarpoolDbContext db;
    private readonly Utilizador dono = new() { Nome = "Dono", Email = "dono@estg.ipp.pt", EmailConfirmado = true };
    private readonly Utilizador outro = new() { Nome = "Outro", Email = "outro@estg.ipp.pt", EmailConfirmado = true };

    public LigacoesExternasTests()
    {
        ligacao.Open();
        db = new CampusCarpoolDbContext(new DbContextOptionsBuilder<CampusCarpoolDbContext>().UseBaseDeTeste(ligacao).Options);
        db.Database.CriarEsquemaDeTeste();
        db.AddRange(dono, outro);
        db.SaveChanges();
    }

    public void Dispose()
    {
        db.Dispose();
        ligacao.Dispose();
    }

    private UtilizadoresController Controller(Guid utilizadorId) => new(ServicosDeTeste.CriarPerfil(db))
    {
        ControllerContext = new ControllerContext
        {
            HttpContext = new DefaultHttpContext
            {
                User = new ClaimsPrincipal(new ClaimsIdentity(
                    [new Claim(ClaimTypes.NameIdentifier, utilizadorId.ToString())], "Teste"))
            }
        }
    };

    [Fact]
    public async Task I110_54_AdicionarLigacao_ApareceNoPerfil()
    {
        var resultado = await Controller(dono.Id).AdicionarLigacao(
            new("https://github.com/exemplo", " GitHub "), default);

        Assert.Equal(201, Assert.IsType<ObjectResult>(resultado).StatusCode);

        var perfil = Assert.IsType<OkObjectResult>(await Controller(dono.Id).ConsultarPerfil(default)).Value!;
        var ligacoes = Assert.IsType<List<LigacaoPerfil>>(
            perfil.GetType().GetProperty("LigacoesExternas")!.GetValue(perfil));
        var ligacaoGuardada = Assert.Single(ligacoes);
        Assert.Equal("https://github.com/exemplo", ligacaoGuardada.Url);
        Assert.Equal("GitHub", ligacaoGuardada.Descricao);
    }

    [Theory]
    [InlineData("javascript:alert(1)")]
    [InlineData("github.com/exemplo")]
    [InlineData("ftp://exemplo.pt")]
    [InlineData("")]
    public async Task I110_55_LigacaoQueNaoEHttp_Devolve400(string url)
    {
        RespostasDeErro.AssertErro(await Controller(dono.Id).AdicionarLigacao(new(url, null), default), 400, "Ligação inválida: indica um URL http ou https.");
        Assert.Empty(db.LigacoesExternas);
    }

    [Fact]
    public async Task I110_56_MaximoDeCincoLigacoes()
    {
        for (var i = 0; i < 5; i++)
            Assert.IsType<ObjectResult>(await Controller(dono.Id).AdicionarLigacao(new($"https://exemplo.pt/{i}", null), default));

        RespostasDeErro.AssertErro(await Controller(dono.Id).AdicionarLigacao(new("https://exemplo.pt/6", null), default), 400, "O perfil já tem o número máximo de ligações.");
        Assert.Equal(5, await db.LigacoesExternas.CountAsync());
    }

    [Fact]
    public async Task I110_57_RemoverLigacao_SoODono()
    {
        var criada = Assert.IsType<LigacaoPerfil>(
            Assert.IsType<ObjectResult>(await Controller(dono.Id).AdicionarLigacao(new("https://exemplo.pt", null), default)).Value);

        RespostasDeErro.AssertErro(await Controller(outro.Id).RemoverLigacao(criada.Id, default), 404, "Ligação não encontrada.");
        Assert.Equal(1, await db.LigacoesExternas.CountAsync());

        Assert.IsType<NoContentResult>(await Controller(dono.Id).RemoverLigacao(criada.Id, default));
        Assert.Empty(db.LigacoesExternas);
    }

    // RF-F001-15: outro pedido grava entre a contagem e a gravação deste; o índice único recusa este.
    [Fact]
    public async Task I112_140_PedidoSimultaneo_Devolve409_ENaoGravaASegunda()
    {
        var repositorio = new RepositorioComPedidoSimultaneo(db, dono.Id);
        var perfis = new PerfilService(
            new RepositorioUtilizadores(db), repositorio,
            new AvaliacaoService(new RepositorioAvaliacoes(db)), new UnidadeDeTrabalhoEfCore(db));

        var resultado = await perfis.AdicionarLigacaoAsync(dono.Id, "https://exemplo.pt/segunda", null, default);

        Assert.Equal(TipoErro.Conflito, resultado.Erro?.Tipo);
        Assert.Equal("https://exemplo.pt/primeira", (await db.LigacoesExternas.AsNoTracking().SingleAsync()).Url);
    }

    /// <summary>Repositório que, logo depois da primeira listagem, grava a ligação de um «outro pedido».</summary>
    private sealed class RepositorioComPedidoSimultaneo(CampusCarpoolDbContext db, Guid utilizadorId)
        : IRepositorioLigacoesExternas
    {
        private readonly RepositorioLigacoesExternas real = new(db);
        private bool jaGravou;

        public async Task<IReadOnlyList<LigacaoExterna>> ListarAsync(Guid id, CancellationToken ct)
        {
            var lista = await real.ListarAsync(id, ct);

            if (!jaGravou)
            {
                jaGravou = true;
                await db.Database.ExecuteSqlInterpolatedAsync(
                    $"INSERT INTO LigacoesExternas (Id, UtilizadorId, Url, Ordem) VALUES ({Guid.NewGuid()}, {utilizadorId}, 'https://exemplo.pt/primeira', 1)",
                    ct);
            }

            return lista;
        }

        public Task<LigacaoExterna?> ObterAsync(Guid ligacaoId, Guid id, CancellationToken ct) => real.ObterAsync(ligacaoId, id, ct);

        public void Adicionar(LigacaoExterna ligacao) => real.Adicionar(ligacao);

        public void Remover(LigacaoExterna ligacao) => real.Remover(ligacao);
    }
}
