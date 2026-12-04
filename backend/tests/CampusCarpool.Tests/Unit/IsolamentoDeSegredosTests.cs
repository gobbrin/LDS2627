using Microsoft.Extensions.Configuration;
using Xunit;

namespace CampusCarpool.Tests.Unit;

/// <summary>
/// Os testes nunca veem as chaves de integração da máquina de quem os corre (HERE, OpenRouteService, Firebase e Brevo):
/// sem elas, nenhum teste gasta quota nos mapas, envia um push ou envia um email verdadeiro.
/// </summary>
public class IsolamentoDeSegredosTests
{
    /// <summary>
    /// Cada variável que <c>IsolamentoDeSegredos</c> esvazia. Tirar uma delas da lista do isolamento faz falhar o caso
    /// correspondente.
    /// </summary>
    [Theory]
    [InlineData("Here__ApiKey")]
    [InlineData("Maps__ApiKey")]
    [InlineData("Firebase__ProjectId")]
    [InlineData("Firebase__ClientEmail")]
    [InlineData("Firebase__PrivateKey")]
    [InlineData("Brevo__ApiKey")]
    [InlineData("Brevo__FromEmail")]
    public void ChaveDeIntegracaoFicaVazia(string variavel)
    {
        // O teste monta a sua própria configuração com as mesmas fontes que o host lê, pela mesma ordem (User Secrets e
        // depois variáveis de ambiente, que ganham): a chave fica vazia mesmo que exista nos User Secrets.
        var configuracao = new ConfigurationBuilder()
            .AddUserSecrets<Program>(optional: true)
            .AddEnvironmentVariables()
            .Build();
        var chaveDeConfiguracao = variavel.Replace("__", ":");

        // Vazia, e não apenas ausente: é a variável vazia que se sobrepõe aos User Secrets.
        Assert.Equal("", Environment.GetEnvironmentVariable(variavel));
        Assert.True(string.IsNullOrEmpty(configuracao[chaveDeConfiguracao]));
    }
}
