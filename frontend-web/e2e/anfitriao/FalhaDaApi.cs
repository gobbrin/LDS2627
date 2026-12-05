using System.Collections.Concurrent;

namespace AnfitriaoTestes;

/// <summary>
/// Falha temporária da própria API, só para os pedidos feitos com a sessão de certas contas. É a parte «falhas
/// controladas» do AUX-13 da especificação dos testes de sistema mobile, usada no TSM-025 (pesquisa que falha e
/// recupera depois de restaurado o serviço), no TSM-062 e no TSM-063. Há três formas (<see cref="Modo"/>):
/// 503 com <c>{ erro }</c> (a app mostra o texto da API), 503 sem corpo (a app mostra o seu próprio texto) e a
/// ligação cortada sem resposta (a app trata-a como falta de rede).
/// </summary>
/// <remarks>
/// Como a <see cref="FalhaDosMapas"/>, vale por conta e não para toda a API: um teste que a ligue não faz falhar
/// os outros que corram ao mesmo tempo. O passo posto no início da API lê o utilizador (<c>sub</c>) do token de
/// cada pedido; se a conta estiver na lista, falha logo e o pedido não chega aos controllers. O token não é
/// validado aqui: só serve para escolher a conta.
/// </remarks>
public sealed class FalhaDaApi : IStartupFilter
{
    /// <summary>Texto do erro devolvido no modo <see cref="Modo.Erro"/>, no formato <c>{ erro }</c> da API.</summary>
    public const string Mensagem = "Serviço temporariamente indisponível. Tenta novamente dentro de momentos.";

    /// <summary>Como falham os pedidos de uma conta.</summary>
    public enum Modo
    {
        /// <summary>503 com <c>{ erro }</c>, como a API com um serviço em baixo.</summary>
        Erro,

        /// <summary>503 sem corpo, como o de um proxy à frente da API.</summary>
        SemCorpo,

        /// <summary>A ligação é cortada sem resposta (para o cliente, uma falha de rede).</summary>
        Ligacao,
    }

    // Contas com a API em falha e o modo de cada uma.
    private readonly ConcurrentDictionary<string, Modo> _contas = new(StringComparer.OrdinalIgnoreCase);

    /// <summary>Liga ou desliga a falha da API para uma conta.</summary>
    /// <param name="utilizadorId">Identificador da conta (o <c>sub</c> do token).</param>
    /// <param name="ativa">Verdadeiro para os pedidos desta conta falharem.</param>
    /// <param name="modo">Como falham (por omissão, 503 com <c>{ erro }</c>).</param>
    public void Definir(Guid utilizadorId, bool ativa, Modo modo = Modo.Erro)
    {
        if (ativa) _contas[utilizadorId.ToString()] = modo;
        else _contas.TryRemove(utilizadorId.ToString(), out _);
    }

    /// <summary>Junta, antes do pipeline da API, o passo que faz falhar os pedidos das contas marcadas.</summary>
    /// <param name="seguinte">Pipeline da API.</param>
    public Action<IApplicationBuilder> Configure(Action<IApplicationBuilder> seguinte) => app =>
    {
        app.Use(async (contexto, proximo) =>
        {
            // Sem contas em falha, nem se lê o token.
            string? conta = _contas.IsEmpty ? null : ContaDoPedido.Ler(contexto.Request.Headers.Authorization.ToString());
            if (conta is null || !_contas.TryGetValue(conta, out Modo modo))
            {
                await proximo(contexto);
                return;
            }

            if (modo == Modo.Ligacao)
            {
                // Fecha a ligação sem enviar nada: o cliente recebe um erro de rede, não um código HTTP.
                contexto.Abort();
                return;
            }

            contexto.Response.StatusCode = StatusCodes.Status503ServiceUnavailable;
            if (modo == Modo.Erro) await contexto.Response.WriteAsJsonAsync(new { erro = Mensagem });
        });
        seguinte(app);
    };
}
