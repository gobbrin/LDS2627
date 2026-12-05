using CampusCarpool.Domain.Entities;
namespace CampusCarpool.Application.Abstractions.Persistence;

/// <summary>Acesso a dados das avaliações e das consultas de que o <c>AvaliacaoService</c> precisa.</summary>
/// <remarks>Implementado por <c>Infrastructure/Repositories/RepositorioAvaliacoes.cs</c>.</remarks>
public interface IRepositorioAvaliacoes
{
    /// <summary>Obtém a viagem, só para leitura; <c>null</c> se não existir.</summary>
    Task<Viagem?> ObterViagemAsync(Guid viagemId, CancellationToken ct);
    /// <summary>Indica se o utilizador existe e tem a conta confirmada; uma conta por confirmar conta como inexistente (I112).</summary>
    Task<bool> UtilizadorConfirmadoAsync(Guid id, CancellationToken ct);
    /// <summary>Indica se o passageiro tem participação <c>Aceite</c> na viagem (elegibilidade, P-16).</summary>
    Task<bool> ParticipacaoAceiteAsync(Guid viagemId, Guid passageiroId, CancellationToken ct);
    /// <summary>
    /// Procura uma viagem concluída em que os dois utilizadores participaram (cada um como condutor ou com participação
    /// <c>Aceite</c>, P-16); a mais recente, se houver várias.
    /// </summary>
    /// <returns>O id da viagem, ou <c>null</c> se não houver nenhuma.</returns>
    Task<Guid?> ObterViagemConcluidaEmComumAsync(Guid utilizadorA, Guid utilizadorB, CancellationToken ct);
    /// <summary>Obtém a avaliação atual do par (avaliador, avaliado), em qualquer viagem (RF-F007-04); fica rastreada para ser alterada.</summary>
    Task<Avaliacao?> ObterPorParAsync(Guid avaliadorId, Guid avaliadoId, CancellationToken ct);
    /// <summary>Insere a avaliação, se for nova, e grava as alterações.</summary>
    /// <returns><c>false</c> se a BD recusar a gravação, por exemplo pelo índice único do par.</returns>
    Task<bool> GuardarAsync(Avaliacao avaliacao, CancellationToken ct);
    /// <summary>Lista as classificações recebidas pelos utilizadores indicados, para calcular as médias em memória.</summary>
    Task<IReadOnlyList<ClassificacaoRecebida>> ListarClassificacoesAsync(IReadOnlyCollection<Guid> ids, CancellationToken ct);
}

/// <summary>Classificação recebida por um utilizador.</summary>
public sealed record ClassificacaoRecebida(Guid AvaliadoId, byte Classificacao);
