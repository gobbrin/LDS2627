using System.Runtime.CompilerServices;

namespace CampusCarpool.Tests;

/// <summary>
/// Isolamento dos testes face aos segredos da máquina de quem os corre.
/// </summary>
/// <remarks>
/// Quem desenvolve tem a chave HERE, as chaves do Firebase e a chave do Brevo reais nos User Secrets. Os hosts de teste
/// (<c>WebApplicationFactory</c>) leem essa configuração, e os testes de rota passavam a fazer pedidos verdadeiros à
/// HERE (gastando quota) em vez de usarem a linha reta de reserva; dois testes de contrato falhavam só nesta máquina.
/// Na CI não há segredos, por isso lá nunca se via. A chave e o remetente do Brevo também ficam vazios: um host de teste
/// que não troque o <c>IServicoEmail</c> podia enviar emails verdadeiros.
/// As variáveis de ambiente têm precedência sobre os User Secrets: ficam vazias antes de qualquer host arrancar.
/// Os testes que precisam de uma chave (fictícia) passam-na na sua própria configuração em memória.
/// </remarks>
internal static class IsolamentoDeSegredos
{
    /// <summary>Corre uma vez, quando o assembly de testes é carregado, antes de qualquer teste.</summary>
    [ModuleInitializer]
    internal static void Isolar()
    {
        foreach (var chave in new[]
        {
            "Here__ApiKey", "Maps__ApiKey", "Firebase__ProjectId", "Firebase__ClientEmail", "Firebase__PrivateKey",
            "Brevo__ApiKey", "Brevo__FromEmail"
        })
        {
            Environment.SetEnvironmentVariable(chave, "");
        }
    }
}
