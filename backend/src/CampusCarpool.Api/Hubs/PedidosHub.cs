using System.IdentityModel.Tokens.Jwt;
using System.Security.Claims;
using CampusCarpool.Application.Identidade;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.SignalR;

namespace CampusCarpool.Api.Hubs;

/// <summary>
/// Hub SignalR <c>/hubs/pedidos</c>: canal em tempo real dos eventos de pedidos (P-05, RF-F006-09, RF-F006-15).
/// </summary>
/// <remarks>
/// Não tem métodos: o cliente só recebe eventos, enviados pelo <c>NotificadorPedidosSignalR</c>. Exige
/// autenticação; como o WebSocket do browser não envia cabeçalhos, a ligação leva na query string um bilhete de uso
/// único (<c>?bilhete=</c>, <see cref="BilhetesHub"/>), que o <c>OnMessageReceived</c> do <c>Program.cs</c> troca pelo
/// JWT da sessão; o JWT não vai no endereço, que fica nos logs de acesso (DC-46, DEF-BE-055). Um token revogado é
/// recusado ao ligar, a ligação fecha quando o token expira e fecha logo no fim de sessão (I112), pela
/// <see cref="LigacoesPorSessao"/>.
/// </remarks>
/// <param name="ligacoes">Lista das ligações abertas por sessão (Singleton).</param>
/// <param name="autenticacao">Serviço que diz se o token da sessão já foi revogado.</param>
[Authorize]
public sealed class PedidosHub(LigacoesPorSessao ligacoes, IAutenticacaoService autenticacao) : Hub
{
    /// <summary>
    /// Guarda a ligação nova com o <c>jti</c> do token, para o fim de sessão a poder fechar. Se o fim de sessão chegou
    /// entre a validação do token e este registo, fecha já a ligação (RC26-04): o <c>FecharDaSessao</c> correu antes de
    /// ela estar na lista e não a podia fechar.
    /// </summary>
    public override async Task OnConnectedAsync()
    {
        ligacoes.Registar(Context);

        string? jti = Context.User?.FindFirstValue(JwtRegisteredClaimNames.Jti);

        bool revogado;

        try
        {
            revogado = jti is not null && await autenticacao.TokenRevogadoAsync(jti, Context.ConnectionAborted);
        }
        catch
        {
            // Se ligar falha, o SignalR não chama OnDisconnectedAsync: a ligação é esquecida aqui (RV66-05).
            ligacoes.Remover(Context.ConnectionId);
            throw;
        }

        if (revogado)
        {
            ligacoes.Remover(Context.ConnectionId);
            Context.Abort();
            return;
        }

        await base.OnConnectedAsync();
    }

    /// <summary>Esquece a ligação que fechou.</summary>
    /// <param name="exception">Erro que fechou a ligação, se houve.</param>
    public override Task OnDisconnectedAsync(Exception? exception)
    {
        ligacoes.Remover(Context.ConnectionId);
        return base.OnDisconnectedAsync(exception);
    }
}
