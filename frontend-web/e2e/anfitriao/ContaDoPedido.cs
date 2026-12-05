using System.IdentityModel.Tokens.Jwt;

namespace AnfitriaoTestes;

/// <summary>
/// Lê a conta de um pedido a partir da sessão. Usada pelas operações auxiliares que agem só para certas contas
/// (falha da API, falha dos mapas e registo do hub).
/// </summary>
public static class ContaDoPedido
{
    /// <summary>Devolve o utilizador (<c>sub</c>) do token do cabeçalho «Bearer &lt;token&gt;».</summary>
    /// <param name="autorizacao">Valor do cabeçalho Authorization (pode vir vazio).</param>
    /// <returns>O <c>sub</c> do token; null sem cabeçalho Bearer ou com um token que não se consegue ler.</returns>
    public static string? Ler(string autorizacao)
    {
        const string Prefixo = "Bearer ";
        if (!autorizacao.StartsWith(Prefixo, StringComparison.Ordinal)) return null;

        // Só se lê o token (não se valida a assinatura): a própria API valida-o a seguir.
        var leitor = new JwtSecurityTokenHandler();
        string token = autorizacao[Prefixo.Length..];
        if (!leitor.CanReadToken(token)) return null;

        return leitor.ReadJwtToken(token).Subject;
    }
}
