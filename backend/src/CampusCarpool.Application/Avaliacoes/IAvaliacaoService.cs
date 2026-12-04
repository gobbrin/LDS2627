using CampusCarpool.Application.Comum;

namespace CampusCarpool.Application.Avaliacoes;

/// <summary>Regras das avaliações entre participantes (F007).</summary>
public interface IAvaliacaoService
{
    /// <summary>
    /// Cria a avaliação de <paramref name="avaliadoId"/> por <paramref name="avaliadorId"/> no contexto de uma viagem (RF-F007-01).
    /// </summary>
    /// <param name="viagemId">Viagem concluída em que ambos participaram.</param>
    /// <param name="avaliadorId">Autor (utilizador autenticado).</param>
    /// <param name="avaliadoId">Utilizador avaliado.</param>
    /// <param name="classificacao">Valor de 1 a 5.</param>
    /// <param name="ct">Cancelamento do pedido.</param>
    /// <returns>
    /// A avaliação; erro 400 com valor fora de 1 a 5 ou ao avaliar-se a si próprio (RF-F007-03); 404 se a viagem ou um
    /// dos utilizadores não existir; 409 com a viagem não concluída, se algum dos dois não participou (P-16,
    /// RF-F007-02) ou se já existe avaliação do par (RF-F007-04).
    /// </returns>
    Task<Resultado<AvaliacaoRegistada>> CriarAsync(Guid viagemId, Guid avaliadorId, Guid avaliadoId, int classificacao, CancellationToken ct);

    /// <summary>Substitui o valor da avaliação existente do par (RF-F007-05).</summary>
    /// <returns>A avaliação; erro 400 com valor fora de 1 a 5; 404 se não existir avaliação deste avaliador sobre este avaliado.</returns>
    Task<Resultado<AvaliacaoRegistada>> AlterarAsync(Guid avaliadorId, Guid avaliadoId, int classificacao, CancellationToken ct);

    /// <summary>
    /// Devolve a avaliação que <paramref name="avaliadorId"/> deu a <paramref name="avaliadoId"/>, para o ecrã de alteração
    /// mostrar o valor atual (RF-F007-05, DEF-BE-041). Só o próprio autor a lê: o avaliador é sempre o utilizador autenticado.
    /// </summary>
    /// <returns>A avaliação; erro 404 se não existir avaliação deste avaliador sobre este avaliado.</returns>
    Task<Resultado<AvaliacaoRegistada>> ObterMinhaAsync(Guid avaliadorId, Guid avaliadoId, CancellationToken ct);

    /// <summary>
    /// Indica uma viagem concluída em que <paramref name="avaliadorId"/> e <paramref name="avaliadoId"/> participaram,
    /// para o perfil público poder criar a avaliação (UC-F007-01, RC27-D1). Usa a regra de elegibilidade do
    /// <see cref="CriarAsync"/> (P-16): condutor, ou passageiro com participação aceite.
    /// </summary>
    /// <returns>A viagem (a mais recente); erro 404 para o próprio, para uma conta inexistente ou por confirmar, ou sem viagem em comum.</returns>
    Task<Resultado<ViagemEmComum>> ObterViagemEmComumAsync(Guid avaliadorId, Guid avaliadoId, CancellationToken ct);

    /// <summary>Devolve a média e o número de avaliações recebidas por um utilizador (RF-F007-08 a RF-F007-10, I112).</summary>
    /// <returns>A média e o contador, ou erro 404 se o utilizador não existir ou tiver a conta por confirmar.</returns>
    Task<Resultado<ResumoAvaliacoes>> ConsultarAsync(Guid utilizadorId, CancellationToken ct);
}
