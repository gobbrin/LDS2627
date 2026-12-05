using System.Collections.Concurrent;
using System.IdentityModel.Tokens.Jwt;
using Microsoft.AspNetCore.SignalR;

namespace AnfitriaoTestes;

/// <summary>
/// Registo das ligações ao tempo real feitas pelos clientes: cada pedido de bilhete
/// (<c>POST /api/v1/autenticacao/bilhete-hub</c>) e cada ligação ao hub (<c>/hubs/pedidos</c>). É a parte «capturar
/// eventos» do AUX-13 da especificação dos testes de sistema mobile, usada no TSM-074 (o cliente pede um bilhete antes
/// de cada ligação e nunca põe o token de sessão no endereço) e no TSM-051 (esperar que a app esteja ligada).
/// </summary>
/// <remarks>
/// Guarda apenas indicadores dos parâmetros e assinala a ligação depois de o hub a aceitar.
/// </remarks>
public sealed class RegistoDoHub : IStartupFilter, IHubFilter
{
    /// <summary>Um pedido registado, pela ordem de chegada.</summary>
    /// <param name="Metodo">Método HTTP (<c>POST</c>, <c>GET</c>).</param>
    /// <param name="Caminho">Caminho do pedido, sem a parte depois de <c>?</c>.</param>
    /// <param name="ComBilhete">Se a ligação pediu entrada com o parâmetro bilhete preenchido.</param>
    /// <param name="ComToken">Se o endereço leva access_token ou um valor com formato de JWT.</param>
    /// <param name="Conta">Conta do token (<c>sub</c>) no pedido do bilhete; vazio nas ligações ao hub.</param>
    public sealed record Pedido(string Metodo, string Caminho, bool ComBilhete, bool ComToken, string Conta);

    // Pedidos registados, pela ordem de chegada.
    private readonly ConcurrentQueue<Pedido> _pedidos = new();
    private readonly ConcurrentDictionary<string, byte> _contasLigadas = new(StringComparer.Ordinal);

    /// <summary>Os pedidos registados até agora, pela ordem de chegada.</summary>
    public IReadOnlyList<Pedido> Pedidos() => _pedidos.ToArray();

    /// <summary>Apaga o registo (cada teste começa com ele vazio).</summary>
    public void Limpar()
    {
        _pedidos.Clear();
        _contasLigadas.Clear();
    }

    /// <summary>Diz se o hub acabou de inicializar uma ligação da conta desde a última limpeza.</summary>
    public bool Ligou(string conta) => _contasLigadas.ContainsKey(conta);

    /// <summary>Assinala a conta depois de terminar OnConnectedAsync, sem guardar o bilhete nem o JWT.</summary>
    public async Task OnConnectedAsync(HubLifetimeContext contexto, Func<HubLifetimeContext, Task> seguinte)
    {
        await seguinte(contexto);
        if (!contexto.Context.ConnectionAborted.IsCancellationRequested && contexto.Context.UserIdentifier is string conta)
            _contasLigadas.TryAdd(conta, 0);
    }

    /// <summary>Junta, antes do pipeline da API, o passo que regista os pedidos do tempo real.</summary>
    /// <param name="seguinte">Pipeline da API.</param>
    public Action<IApplicationBuilder> Configure(Action<IApplicationBuilder> seguinte) => app =>
    {
        app.Use(async (contexto, proximo) =>
        {
            string caminho = contexto.Request.Path.Value ?? "";
            if (caminho.StartsWith("/hubs/pedidos", StringComparison.OrdinalIgnoreCase)
                || caminho.EndsWith("/autenticacao/bilhete-hub", StringComparison.OrdinalIgnoreCase))
            {
                string conta = ContaDoPedido.Ler(contexto.Request.Headers.Authorization.ToString()) ?? "";
                var parametros = contexto.Request.Query;
                bool comBilhete = parametros.TryGetValue("bilhete", out var bilhete) && !string.IsNullOrEmpty(bilhete);
                var leitor = new JwtSecurityTokenHandler();
                bool comToken = parametros.ContainsKey("access_token") || parametros.SelectMany(parametro => parametro.Value)
                    .Any(valor => !string.IsNullOrEmpty(valor) && leitor.CanReadToken(valor));
                _pedidos.Enqueue(new Pedido(contexto.Request.Method, caminho, comBilhete, comToken, conta));
            }

            await proximo(contexto);
        });
        seguinte(app);
    };
}
