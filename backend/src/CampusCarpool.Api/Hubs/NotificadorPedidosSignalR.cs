using CampusCarpool.Application.Abstractions.Integrations;
using Microsoft.AspNetCore.SignalR;

namespace CampusCarpool.Api.Hubs;

/// <summary>Corpo dos eventos em tempo real: o cliente vai buscar os detalhes por HTTP.</summary>
/// <param name="PedidoId">Pedido a que o evento se refere.</param>
public sealed record EventoPedido(Guid PedidoId);

/// <summary>Implementação SignalR de <see cref="INotificadorPedidosTempoReal"/>: envia eventos pelo <see cref="PedidosHub"/>.</summary>
/// <remarks>
/// Cada evento vai para todas as ligações do utilizador (<c>Clients.User</c>, identificado pelo
/// <see cref="PedidosUserIdProvider"/>), com o nome <c>PedidoRecebido</c>, <c>PedidoAceite</c> ou
/// <c>PedidoRejeitado</c> e o corpo <see cref="EventoPedido"/>.
/// Uma falha de envio só fica no log: a operação que a originou já está gravada e não é desfeita.
/// </remarks>
public sealed class NotificadorPedidosSignalR(
    IHubContext<PedidosHub> hubContext,
    ILogger<NotificadorPedidosSignalR> logger) : INotificadorPedidosTempoReal
{
    /// <inheritdoc />
    public Task PedidoRecebidoAsync(Guid destinatarioId, Guid pedidoId, CancellationToken ct)
    {
        return EnviarEventoAsync(
            destinatarioId,
            pedidoId,
            "PedidoRecebido",
            ct);
    }

    /// <inheritdoc />
    public Task PedidoAceiteAsync(Guid destinatarioId, Guid pedidoId, CancellationToken ct)
    {
        return EnviarEventoAsync(
            destinatarioId,
            pedidoId,
            "PedidoAceite",
            ct);
    }

    /// <inheritdoc />
    public Task PedidoRejeitadoAsync(Guid destinatarioId, Guid pedidoId, CancellationToken ct)
    {
        return EnviarEventoAsync(
            destinatarioId,
            pedidoId,
            "PedidoRejeitado",
            ct);
    }

    // Envia o evento com o ID do pedido a todas as ligações do destinatário (RF-F006-09 e RF-F006-15).
    // Uma falha só fica no log (aviso); a operação já gravada não é desfeita.
    private async Task EnviarEventoAsync(Guid destinatarioId, Guid pedidoId, string nomeEvento, CancellationToken ct)
    {
        try
        {
            await hubContext.Clients
                .User(destinatarioId.ToString("D"))
                .SendAsync(
                    nomeEvento,
                    new EventoPedido(pedidoId),
                    ct);
        }
        catch (Exception ex)
        {
            AvisoFalhaEnvioSignalR(logger, nomeEvento, pedidoId, destinatarioId, ex);
        }
    }

    private static readonly Action<
        ILogger,
        string,
        Guid,
        Guid,
        Exception?> AvisoFalhaEnvioSignalR =
        LoggerMessage.Define<string, Guid, Guid>(
            LogLevel.Warning,
            new EventId(1, nameof(AvisoFalhaEnvioSignalR)),
            "Não foi possível enviar o evento SignalR {NomeEvento} para o pedido {PedidoId} e o destinatário {DestinatarioId}.");
}
