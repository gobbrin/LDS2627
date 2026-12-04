namespace CampusCarpool.Api.Configuration;

/// <summary>Origens que podem chamar a API a partir do browser (DC-45, RNF-COM-01).</summary>
/// <remarks>
/// A lista vem de <c>Cors:Origens</c>; vazia, nenhum browser noutra origem chama a API. Não há credenciais do browser
/// (cookies): o cliente envia o token no cabeçalho <c>Authorization</c> e o web liga ao hub por WebSocket sem
/// negociação, com o bilhete no endereço; por isso não se autorizam credenciais (RC28-C1). O cliente Android não usa
/// CORS.
/// </remarks>
public static class PoliticaCors
{
    private const string Seccao = "Cors:Origens";

    /// <summary>Regista a política por omissão com as origens da configuração.</summary>
    /// <param name="services">Coleção de serviços da aplicação.</param>
    /// <param name="configuration">Configuração da aplicação.</param>
    /// <returns>A mesma coleção, para encadear chamadas.</returns>
    public static IServiceCollection AddPoliticaCors(this IServiceCollection services, IConfiguration configuration)
    {
        var origens = configuration.GetSection(Seccao).Get<string[]>() ?? [];

        return services.AddCors(options => options.AddDefaultPolicy(politica =>
            politica.WithOrigins(origens).AllowAnyHeader().AllowAnyMethod()));
    }
}
