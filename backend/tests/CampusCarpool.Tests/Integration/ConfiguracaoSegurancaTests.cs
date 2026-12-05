using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Extensions.Configuration;
using Xunit;

namespace CampusCarpool.Tests.Integration;

// I110 — API-01/DEF-BE-026, C3/DC-18, C4: o appsettings.json versionado
// não pode ter segredos e a API não pode arrancar sem uma Jwt:Key própria.
public sealed class ConfiguracaoSegurancaTests
{
    private sealed class ApiSemChaveFactory(string? chave) : WebApplicationFactory<Program>
    {
        protected override void ConfigureWebHost(IWebHostBuilder builder)
        {
            builder.UseSetting(
                "ConnectionStrings:DefaultConnection",
                "Server=(local);Database=CampusCarpool_Tests;");

            // Sobrepõe-se a User Secrets ou variáveis de ambiente da máquina.
            builder.UseSetting("Jwt:Key", chave ?? string.Empty);
        }
    }

    private static IConfigurationRoot LerAppSettingsVersionado()
    {
        var pasta = new DirectoryInfo(AppContext.BaseDirectory);

        while (pasta is not null)
        {
            var caminho = Path.Combine(
                pasta.FullName, "src", "CampusCarpool.Api", "appsettings.json");

            if (File.Exists(caminho))
            {
                return new ConfigurationBuilder()
                    .AddJsonFile(caminho, optional: false, reloadOnChange: false)
                    .Build();
            }

            pasta = pasta.Parent;
        }

        throw new FileNotFoundException(
            "src/CampusCarpool.Api/appsettings.json não encontrado.");
    }

    [Fact]
    public void I110_01_AppSettingsVersionado_NaoTemJwtKeyNemMapsApiKey()
    {
        var config = LerAppSettingsVersionado();

        Assert.True(string.IsNullOrEmpty(config["Jwt:Key"]));
        Assert.True(string.IsNullOrEmpty(config["Maps:ApiKey"]));
    }

    [Fact]
    public void I110_02_AppSettingsVersionado_ConfirmUrlApontaParaConfirmarConta()
    {
        var config = LerAppSettingsVersionado();

        Assert.EndsWith("/confirmar-conta", config["Frontend:ConfirmUrl"]);
    }

    [Fact]
    public void I110_03_AppSettingsVersionado_NaoTemSecaoEmailMorta()
    {
        var config = LerAppSettingsVersionado();

        Assert.False(config.GetSection("Email").Exists());
    }

    /// <summary>
    /// RC28-03: o appsettings.json versionado não traz ligação à BD (antes trazia uma LocalDB, que não existe em Linux
    /// nem em Docker, e por isso a recusa do arranque sem ligação nunca acontecia). Como a <c>Jwt:Key</c>, a ligação
    /// vem de User Secrets ou de variáveis de ambiente.
    /// </summary>
    [Fact]
    public void I112_154_AppSettingsVersionado_NaoTemLigacaoABaseDeDados()
    {
        var config = LerAppSettingsVersionado();

        Assert.True(string.IsNullOrEmpty(config.GetConnectionString("DefaultConnection")));
    }

    [Theory]
    [InlineData(null)]
    [InlineData("chave-curta")]
    public void I110_04_ArranqueSemJwtKeyValida_Recusado(string? chave)
    {
        using var factory = new ApiSemChaveFactory(chave);

        var erro = Assert.Throws<InvalidOperationException>(
            () => factory.CreateClient());

        Assert.Contains("Jwt:Key", erro.Message);
    }
}
