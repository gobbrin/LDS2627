using System.Collections.Concurrent;
using System.Net;

namespace AnfitriaoTestes;

/// <summary>
/// Falha simulada do serviço de mapas (AUX-08), só para os pedidos feitos com a sessão de certas contas.
/// </summary>
/// <remarks>
/// A especificação pede o serviço de mapas em baixo. Se a falha valesse para toda a API, um teste que a
/// ligasse fazia falhar os outros que corressem ao mesmo tempo. Por isso cada teste liga a falha para a
/// sua conta: o <see cref="Marcador"/> lê o utilizador do token de cada pedido à API e, se estiver na
/// lista, o <see cref="Interruptor"/> responde 503 a todas as chamadas aos mapas feitas por esse pedido,
/// como o fornecedor em baixo. O token não é validado aqui: a API valida-o a seguir, como sempre.
/// </remarks>
public sealed class FalhaDosMapas
{
    // Contas com os mapas em falha.
    private readonly ConcurrentDictionary<string, bool> _contas = new(StringComparer.OrdinalIgnoreCase);

    // Verdadeiro durante um pedido à API feito por uma conta com os mapas em falha.
    private static readonly AsyncLocal<bool> PedidoEmFalha = new();

    /// <summary>Liga ou desliga a falha dos mapas para uma conta.</summary>
    /// <param name="utilizadorId">Identificador da conta (o <c>sub</c> do token).</param>
    /// <param name="ativa">Verdadeiro para os mapas falharem nos pedidos desta conta.</param>
    public void Definir(Guid utilizadorId, bool ativa)
    {
        if (ativa) _contas[utilizadorId.ToString()] = true;
        else _contas.TryRemove(utilizadorId.ToString(), out _);
    }

    /// <summary>
    /// Middleware posto no início da API: marca o pedido se o token for de uma conta com os mapas em falha.
    /// </summary>
    public sealed class Marcador(FalhaDosMapas falha) : IStartupFilter
    {
        /// <summary>Junta o passo de marcação antes do pipeline da API.</summary>
        /// <param name="seguinte">Pipeline da API.</param>
        public Action<IApplicationBuilder> Configure(Action<IApplicationBuilder> seguinte) => app =>
        {
            app.Use(async (contexto, proximo) =>
            {
                PedidoEmFalha.Value = falha.EmFalha(contexto.Request.Headers.Authorization.ToString());
                await proximo(contexto);
            });
            seguinte(app);
        };
    }

    /// <summary>
    /// Fica entre a API e os mapas falsos: com o pedido marcado responde 503; senão, passa aos mapas falsos.
    /// </summary>
    public sealed class Interruptor : DelegatingHandler
    {
        /// <summary>Responde 503 aos pedidos marcados; os outros seguem para os mapas falsos.</summary>
        /// <param name="request">Pedido aos mapas.</param>
        /// <param name="cancellationToken">Cancelamento.</param>
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken)
        {
            if (PedidoEmFalha.Value)
                return Task.FromResult(new HttpResponseMessage(HttpStatusCode.ServiceUnavailable));

            return base.SendAsync(request, cancellationToken);
        }
    }

    // Diz se a conta do pedido (cabeçalho «Bearer <token>») tem os mapas em falha.
    private bool EmFalha(string autorizacao)
    {
        if (_contas.IsEmpty) return false;

        return _contas.ContainsKey(ContaDoPedido.Ler(autorizacao) ?? "");
    }
}
