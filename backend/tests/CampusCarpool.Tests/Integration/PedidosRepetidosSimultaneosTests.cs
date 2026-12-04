using System.Net;
using System.Net.Http.Json;
using System.Reflection;
using CampusCarpool.Application.Abstractions.Persistence;
using CampusCarpool.Application.Comum;
using CampusCarpool.Application.Notificacoes;
using CampusCarpool.Application.Participacoes;
using CampusCarpool.Domain.Entities;
using CampusCarpool.Domain.Enums;
using CampusCarpool.Infrastructure.Persistence;
using CampusCarpool.Infrastructure.Repositories;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>
/// RF-F004-05 (I112): dois pedidos do mesmo passageiro para a mesma viagem ao mesmo tempo. Os dois podem passar a
/// verificação de pedido repetido; o índice único da BD recusa o segundo e o serviço responde 409
/// (<c>ParticipacaoService.GravarENotificarPedidoAsync</c>).
/// </summary>
public sealed class PedidosRepetidosSimultaneosTests
{
    /// <summary>
    /// Repositório que faz tudo como o real, menos gravar o pedido: responde como se a BD tivesse recusado um pedido
    /// repetido (o que o repositório real faz com os erros 2601/2627 do SQL Server).
    /// </summary>
#pragma warning disable CA1852 // O DispatchProxy recusa tipos selados.
    public class RepositorioQueRecusaOPedido : DispatchProxy
#pragma warning restore CA1852
    {
        /// <summary>Repositório real a que se passam as outras chamadas.</summary>
        public IRepositorioParticipacoes Real { get; set; } = null!;

        protected override object? Invoke(MethodInfo? targetMethod, object?[]? args)
        {
            if (targetMethod!.Name == nameof(IRepositorioParticipacoes.AdicionarPedidoAsync))
                return Task.FromResult(false);

            return targetMethod.Invoke(Real, args);
        }
    }

    [Fact]
    /// <summary>
    /// A verificação do pedido repetido passa, mas a BD recusa a gravação: 409 com a mesma mensagem da verificação,
    /// sem push nem notificação gravada.
    /// </summary>
    public async Task I112_161_PedidoRecusadoSoPelaBaseDeDados_Da409SemNotificar()
    {
        using var ligacao = new SqliteConnection("Data Source=:memory:");
        await ligacao.OpenAsync();
        await using var db = new CampusCarpoolDbContext(new DbContextOptionsBuilder<CampusCarpoolDbContext>()
            .UseBaseDeTeste(ligacao)
            .Options);
        await db.Database.CriarEsquemaDeTesteAsync();

        // Uma viagem ativa e um passageiro ainda sem pedido.
        var condutor = new Utilizador { Nome = "Condutor", Email = $"{Guid.NewGuid():N}@estg.ipp.pt", EmailConfirmado = true };
        var passageiro = new Utilizador { Nome = "Passageiro", Email = $"{Guid.NewGuid():N}@estg.ipp.pt", EmailConfirmado = true };
        var viagem = new Viagem
        {
            CondutorId = condutor.Id,
            Origem = "Felgueiras",
            Destino = "Porto",
            OrigemLatitude = 41.3m,
            OrigemLongitude = -8.2m,
            DestinoLatitude = 41.1m,
            DestinoLongitude = -8.6m,
            PartidaEm = DateTime.UtcNow.AddDays(1),
            LugaresOferecidos = 2,
            LugaresDisponiveis = 2
        };
        db.AddRange(condutor, passageiro, viagem);
        await db.SaveChangesAsync();

        var repositorio = DispatchProxy.Create<IRepositorioParticipacoes, RepositorioQueRecusaOPedido>();
        ((RepositorioQueRecusaOPedido)(object)repositorio).Real = new RepositorioParticipacoes(db);
        var fila = new FilaNotificacoesPushFalsa();
        var unidade = new UnidadeDeTrabalhoEfCore(db);
        var servico = new ParticipacaoService(
            repositorio,
            new RepositorioViagens(db),
            unidade,
            new NotificacaoService(new RepositorioNotificacoes(db), fila, unidade),
            new NotificadorPedidosFalso(),
            new RotaViagemFalsa(),
            null!);

        // O destino da viagem tem coordenadas conhecidas: o pedido não precisa dos mapas.
        Resultado<PedidoCriado> resultado = await servico.CriarPedidoAsync(
            viagem.Id, passageiro.Id, recolha: null, destino: "Porto", default);

        Assert.Equal(new Erro(TipoErro.Conflito, PreparacaoDePedido.MensagemPedidoRepetido), resultado.Erro);
        Assert.Empty(fila.Notificacoes);

        // Nada ficou gravado: nem pedido nem notificação.
        db.ChangeTracker.Clear();
        Assert.Equal(0, await db.Participacoes.CountAsync());
        Assert.Equal(0, await db.Notificacoes.CountAsync());
    }

    [SoSqlServerFact]
    /// <summary>
    /// Pela API real em SQL Server: o mesmo passageiro envia dois pedidos para a mesma viagem ao mesmo tempo. Seja a
    /// verificação, seja o índice único a apanhar o segundo, fica um só pedido ativo e a outra resposta é 409.
    /// </summary>
    public async Task I112_162_DoisPedidosSimultaneosDoMesmoPassageiro_SoUmFica()
    {
        using var app = new AplicacaoReal();
        using var condutor = app.ClienteDe(app.CriarUtilizador("Condutor"));
        using var passageiro = app.ClienteDe(app.CriarUtilizador("Passageiro"));
        var viagemId = await AplicacaoReal.CriarViagemAsync(condutor, lugares: 2);

        // Os dois pedidos partem ao mesmo tempo, com o mesmo corpo.
        HttpResponseMessage[] respostas = await Task.WhenAll(Enumerable.Range(0, 2).Select(_ =>
            passageiro.PostAsJsonAsync("/api/v1/pedidos", new { viagemId, recolha = "Maia", destino = (string?)null })));

        // Contagem por código HTTP, por exemplo «201×1, 409×1»: num erro mostra logo o que aconteceu (um 500 seria a
        // exceção da BD por apanhar).
        string contagem = string.Join(", ", respostas
            .GroupBy(resposta => (int)resposta.StatusCode)
            .OrderBy(grupo => grupo.Key)
            .Select(grupo => $"{grupo.Key}×{grupo.Count()}"));

        HttpResponseMessage recusada = respostas.FirstOrDefault(r => r.StatusCode == HttpStatusCode.Conflict)
            ?? respostas[0];
        Assert.Equal("201×1, 409×1", contagem);
        await RespostasDeErro.AssertErroAsync(recusada, HttpStatusCode.Conflict, PreparacaoDePedido.MensagemPedidoRepetido);

        foreach (HttpResponseMessage resposta in respostas)
            resposta.Dispose();

        // A BD confirma: um só pedido do passageiro nesta viagem.
        int pedidos = app.NaBaseDeDados(db => db.Participacoes.Count(p => p.ViagemId == viagemId));
        Assert.Equal(1, pedidos);
    }
}
