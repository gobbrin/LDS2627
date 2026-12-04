using System.Collections.Concurrent;
using CampusCarpool.Application.Abstractions.Integrations;

namespace AnfitriaoTestes;

/// <summary>
/// Serviço de email substituído dos testes de sistema: em vez de enviar, guarda o token de confirmação
/// de cada destinatário (AUX-02). Para os destinatários marcados com <see cref="DefinirFalha"/>, lança
/// uma exceção, como o fornecedor de email em baixo (AUX-09).
/// </summary>
/// <remarks>
/// A falha é por destinatário, e não global, para um teste não fazer falhar o email de outro que corra
/// ao mesmo tempo. A API trata a exceção como trataria a do Brevo: a conta fica gravada e a resposta é 202.
/// </remarks>
public sealed class EmailDeTeste : IServicoEmail
{
    // Tokens enviados a cada destinatário, pela ordem de envio (o último é o mais recente).
    private readonly ConcurrentDictionary<string, ConcurrentQueue<string>> _tokens = new();

    // Destinatários para os quais o envio falha.
    private readonly ConcurrentDictionary<string, bool> _emFalha = new();

    /// <summary>Guarda o token, ou lança a falha simulada se o destinatário estiver marcado.</summary>
    /// <param name="destino">Email do destinatário (já normalizado pela API).</param>
    /// <param name="token">Token em claro da ligação de confirmação.</param>
    /// <param name="ct">Cancelamento (não usado).</param>
    public Task EnviarConfirmacaoAsync(string destino, string token, CancellationToken ct)
    {
        string chave = Normalizar(destino);

        if (_emFalha.ContainsKey(chave))
            throw new InvalidOperationException("Falha simulada do serviço de email (AUX-09).");

        _tokens.GetOrAdd(chave, _ => new ConcurrentQueue<string>()).Enqueue(token);
        return Task.CompletedTask;
    }

    /// <summary>Devolve os tokens enviados ao email, do mais antigo para o mais recente (lista vazia se nenhum).</summary>
    /// <param name="email">Email do destinatário.</param>
    public IReadOnlyList<string> TokensDe(string email) =>
        _tokens.TryGetValue(Normalizar(email), out var fila) ? fila.ToList() : [];

    /// <summary>Liga ou desliga a falha simulada do envio para um email (AUX-09).</summary>
    /// <param name="email">Email do destinatário.</param>
    /// <param name="ativa">Verdadeiro para o envio falhar.</param>
    public void DefinirFalha(string email, bool ativa)
    {
        if (ativa) _emFalha[Normalizar(email)] = true;
        else _emFalha.TryRemove(Normalizar(email), out _);
    }

    // A API grava e envia o email sem espaços nas pontas e em minúsculas.
    private static string Normalizar(string email) => email.Trim().ToLowerInvariant();
}
