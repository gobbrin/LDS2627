using System.Net;
using System.Text;
using System.Text.Json;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>
/// RC21-20: os pedidos de F001 com o JSON exato que a aplicação Android envia (campos opcionais omitidos, logout com
/// <c>{}</c>), copiados de <c>frontend-mobile/core/src/test/.../F001Test.kt</c>.
/// </summary>
/// <remarks>
/// Se um dia um destes campos passar a obrigatório no backend, estes testes falham antes de o telemóvel partir.
/// Sobre a <see cref="AplicacaoReal"/> (pipeline HTTP completo, com a validação de campos a mais ou em falta).
/// </remarks>
public sealed class FormasDoMobileHttpTests
{
    /// <summary>Corpo JSON escrito à mão, tal como sai do cliente Android.</summary>
    private static StringContent Json(string corpo) => new(corpo, Encoding.UTF8, "application/json");

    [Fact]
    public async Task I112_132_AtualizarPerfil_SemOCurso_ComoOMobile_Devolve200()
    {
        using var app = new AplicacaoReal();
        using var cliente = app.ClienteDe(app.CriarUtilizador("Ana"));

        using var resposta = await cliente.PutAsync("/api/v1/utilizadores/me", Json("{\"nome\":\"Ana\",\"instituicao\":\"IPCA\"}"));

        Assert.Equal(HttpStatusCode.OK, resposta.StatusCode);
        using var corpo = JsonDocument.Parse(await resposta.Content.ReadAsStringAsync());
        Assert.Equal("IPCA", corpo.RootElement.GetProperty("instituicao").GetString());
        Assert.Equal(JsonValueKind.Null, corpo.RootElement.GetProperty("curso").ValueKind);
    }

    [Fact]
    public async Task I112_133_AdicionarLigacao_SemADescricao_ComoOMobile_Devolve201()
    {
        using var app = new AplicacaoReal();
        using var cliente = app.ClienteDe(app.CriarUtilizador("Ana"));

        using var resposta = await cliente.PostAsync("/api/v1/utilizadores/me/ligacoes", Json("{\"url\":\"https://a.pt\"}"));

        Assert.Equal(HttpStatusCode.Created, resposta.StatusCode);
        using var corpo = JsonDocument.Parse(await resposta.Content.ReadAsStringAsync());
        Assert.Equal("https://a.pt", corpo.RootElement.GetProperty("url").GetString());
        Assert.Equal(JsonValueKind.Null, corpo.RootElement.GetProperty("descricao").ValueKind);
    }

    [Fact]
    public async Task I112_134_Logout_ComCorpoVazio_ComoOMobileSemTokenPush_Devolve204()
    {
        using var app = new AplicacaoReal();
        using var cliente = app.ClienteDe(app.CriarUtilizador("Ana"));

        using var resposta = await cliente.PostAsync("/api/v1/autenticacao/logout", Json("{}"));

        Assert.Equal(HttpStatusCode.NoContent, resposta.StatusCode);
    }
}
