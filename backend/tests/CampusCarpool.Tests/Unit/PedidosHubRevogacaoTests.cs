using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using CampusCarpool.Api.Hubs;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.AspNetCore.SignalR;
using Xunit;

namespace CampusCarpool.Tests.Unit;

/// <summary>
/// RC26-04 (DEF-BE-056): o fim de sessão pode chegar entre a validação do token na ligação ao hub e o
/// <c>OnConnectedAsync</c>. Nesse caso o <c>FecharDaSessao</c> já correu e a ligação tem de fechar ao registar-se.
/// </summary>
public sealed class PedidosHubRevogacaoTests
{
    /// <summary>Contexto de ligação mínimo: o utilizador com o <c>jti</c> e a contagem de <c>Abort</c>.</summary>
    private sealed class ContextoFalso(string jti) : HubCallerContext
    {
        public int Abortos { get; private set; }
        public override string ConnectionId { get; } = Guid.NewGuid().ToString();
        public override string? UserIdentifier => null;
        public override ClaimsPrincipal? User { get; } =
            new(new ClaimsIdentity([new Claim(JwtRegisteredClaimNames.Jti, jti)], "Teste"));
        public override IDictionary<object, object?> Items { get; } = new Dictionary<object, object?>();
        public override IFeatureCollection Features { get; } = new FeatureCollection();
        public override CancellationToken ConnectionAborted => CancellationToken.None;
        public override void Abort() => Abortos++;
    }

    [Fact]
    public async Task I112_152_TokenRevogadoAntesDoRegisto_FechaALigacao()
    {
        var ligacoes = new LigacoesPorSessao();
        var autenticacao = new AutenticacaoSoRevogacaoFalsa();
        autenticacao.Revogados.Add("sessao-terminada");
        var contexto = new ContextoFalso("sessao-terminada");
        using var hub = new PedidosHub(ligacoes, autenticacao) { Context = contexto };

        await hub.OnConnectedAsync();

        Assert.Equal(1, contexto.Abortos);
        // A ligação não fica na lista: um segundo fim de sessão não tem nada para fechar.
        Assert.Equal(0, ligacoes.FecharDaSessao("sessao-terminada"));
    }

    [Fact]
    public async Task I112_155_TokenValido_FicaRegistadoEAberto()
    {
        var ligacoes = new LigacoesPorSessao();
        var contexto = new ContextoFalso("sessao-ativa");
        using var hub = new PedidosHub(ligacoes, new AutenticacaoSoRevogacaoFalsa()) { Context = contexto };

        await hub.OnConnectedAsync();

        Assert.Equal(0, contexto.Abortos);
        Assert.Equal(1, ligacoes.FecharDaSessao("sessao-ativa"));
    }

    [Fact]
    public async Task I112_156_FalhaAoVerARevogacao_NaoDeixaALigacaoNaLista()
    {
        var ligacoes = new LigacoesPorSessao();
        var autenticacao = new AutenticacaoSoRevogacaoFalsa { Falha = new InvalidOperationException("sem BD") };
        using var hub = new PedidosHub(ligacoes, autenticacao) { Context = new ContextoFalso("sessao-ativa") };

        await Assert.ThrowsAsync<InvalidOperationException>(() => hub.OnConnectedAsync());

        Assert.Equal(0, ligacoes.FecharDaSessao("sessao-ativa"));
    }
}
