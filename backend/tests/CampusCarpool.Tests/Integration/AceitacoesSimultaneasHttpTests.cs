using System.Net;
using CampusCarpool.Domain.Enums;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>
/// RNF-FIA-01 (RC24-04): muitas aceitações simultâneas para o último lugar, pela API real (<see cref="AplicacaoReal"/>).
/// </summary>
/// <remarks>
/// Ao contrário do IT023 (<see cref="ConcorrenciaSqlServerIntegrationTests"/>), que mexe nas entidades à mão, este teste
/// passa pelo controller, pelo <c>ParticipacaoService.AceitarAsync</c>, pela unidade de trabalho e pelo
/// <c>GlobalExceptionHandler</c>. Só em SQL Server: a coluna <c>Versao</c> (<c>rowversion</c>) não existe em SQLite.
/// </remarks>
public sealed class AceitacoesSimultaneasHttpTests
{
    // Pedidos do critério de RNF-FIA-01: 50 aceitações simultâneas para 1 lugar.
    private const int Pedidos = 50;

    [SoSqlServerFact]
    public async Task I112_147_CinquentaAceitacoesSimultaneas_UmLugar_SoUmaPassa()
    {
        using var app = new AplicacaoReal();
        using var condutor = app.ClienteDe(app.CriarUtilizador("Condutor"));
        var viagemId = await AplicacaoReal.CriarViagemAsync(condutor, lugares: 1);

        // Um pedido pendente por passageiro. Cada passageiro faz um só pedido, no seu próprio limite de 100 por minuto.
        var participacoes = new List<Guid>();
        for (var i = 0; i < Pedidos; i++)
        {
            using var passageiro = app.ClienteDe(app.CriarUtilizador($"Passageiro {i}"));
            participacoes.Add(await AplicacaoReal.PedirParticipacaoAsync(passageiro, viagemId));
        }

        // O condutor faz 1 + 50 pedidos: abaixo dos 100 por minuto, mesmo que caiam todos na mesma janela do limitador.
        // Os 50 «aceitar» partem todos ao mesmo tempo.
        HttpResponseMessage[] respostas = await Task.WhenAll(participacoes.Select(id =>
            condutor.PostAsync($"/api/v1/participacoes/{id}/aceitar", null)));

        // Contagem por código HTTP, por exemplo «204×1, 409×49»: num erro mostra logo o que aconteceu (um 500 de
        // bloqueio mútuo na BD, ou dois 204).
        string contagem = string.Join(", ", respostas
            .GroupBy(resposta => (int)resposta.StatusCode)
            .OrderBy(grupo => grupo.Key)
            .Select(grupo => $"{grupo.Key}×{grupo.Count()}"));

        foreach (HttpResponseMessage resposta in respostas)
            resposta.Dispose();

        Assert.Equal($"204×1, 409×{Pedidos - 1}", contagem);

        // A BD confirma: o lugar está ocupado e há um só aceite.
        var (lugaresDisponiveis, aceites) = app.NaBaseDeDados(db => (
            db.Viagens.Single(v => v.Id == viagemId).LugaresDisponiveis,
            db.Participacoes.Count(p => p.ViagemId == viagemId && p.Estado == EstadoParticipacao.Aceite)));

        Assert.Equal(0, lugaresDisponiveis);
        Assert.Equal(1, aceites);
    }
}
