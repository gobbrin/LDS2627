using CampusCarpool.Application.Abstractions.Persistence;
using CampusCarpool.Application.Comum;
using CampusCarpool.Domain.Entities;
using CampusCarpool.Domain.Rules;

namespace CampusCarpool.Application.Avaliacoes;

/// <summary>Implementação das regras das avaliações (F007). Ver <see cref="IAvaliacaoService"/>.</summary>
/// <remarks>
/// A ordem das validações define o erro devolvido quando há vários problemas: valor, auto-avaliação,
/// existência, estado da viagem, elegibilidade e, por fim, avaliação repetida.
/// </remarks>
public sealed class AvaliacaoService(IRepositorioAvaliacoes repositorio) : IAvaliacaoService
{
    private static readonly Erro ClassificacaoInvalida = new(TipoErro.DadosInvalidos, "A classificação deve ser um número inteiro entre 1 e 5.");
    private static readonly Erro UtilizadorNaoEncontrado = new(TipoErro.NaoEncontrado, "Utilizador não encontrado.");
    private static readonly Erro AvaliacaoDoAutorNaoEncontrada = new(TipoErro.NaoEncontrado, "Não existe uma avaliação sua para este utilizador.");

    /// <inheritdoc />
    public async Task<Resultado<AvaliacaoRegistada>> CriarAsync(Guid viagemId, Guid avaliadorId, Guid avaliadoId, int classificacao, CancellationToken ct)
    {
        if (!Avaliacao.ValorValido(classificacao)) return ClassificacaoInvalida;

        if (avaliadorId == avaliadoId)
            return new Erro(TipoErro.DadosInvalidos, "Não podes avaliar-te a ti próprio.");

        var viagem = await repositorio.ObterViagemAsync(viagemId, ct);

        if (viagem is null)
            return new Erro(TipoErro.NaoEncontrado, "Viagem não encontrada.");

        if (!await repositorio.UtilizadorConfirmadoAsync(avaliadorId, ct) || !await repositorio.UtilizadorConfirmadoAsync(avaliadoId, ct))
            return UtilizadorNaoEncontrado;

        if (!viagem.EstaConcluida)
            return new Erro(TipoErro.Conflito, "Só é possível avaliar viagens concluídas.");

        // P-16: o condutor conta como participante; o passageiro precisa de participação aceite.
        var avaliadorElegivel = viagem.CondutorId == avaliadorId || await repositorio.ParticipacaoAceiteAsync(viagemId, avaliadorId, ct);
        var avaliadoElegivel = viagem.CondutorId == avaliadoId || await repositorio.ParticipacaoAceiteAsync(viagemId, avaliadoId, ct);

        if (!avaliadorElegivel || !avaliadoElegivel)
            return new Erro(TipoErro.Conflito, "Ambos os utilizadores devem ter participado na viagem concluída com participação aceite.");

        // RF-F007-04: uma só avaliação por par, seja qual for a viagem. Dois pedidos simultâneos podem passar
        // esta verificação; o índice único do par recusa o segundo.
        if (await repositorio.ObterPorParAsync(avaliadorId, avaliadoId, ct) is not null)
            return new Erro(TipoErro.Conflito, "Já existe uma avaliação deste utilizador. Pode alterar a avaliação existente.");

        var nova = Avaliacao.Criar(viagemId, avaliadorId, avaliadoId, classificacao);

        if (!await repositorio.GuardarAsync(nova, ct))
            return new Erro(TipoErro.Conflito, "Não foi possível registar a avaliação; poderá já existir.");

        return new AvaliacaoRegistada(nova.Classificacao, nova.CriadoEm);
    }

    /// <inheritdoc />
    public async Task<Resultado<AvaliacaoRegistada>> AlterarAsync(Guid avaliadorId, Guid avaliadoId, int classificacao, CancellationToken ct)
    {
        if (!Avaliacao.ValorValido(classificacao)) return ClassificacaoInvalida;

        var avaliacao = await repositorio.ObterPorParAsync(avaliadorId, avaliadoId, ct);

        if (avaliacao is null)
            return AvaliacaoDoAutorNaoEncontrada;

        avaliacao.Alterar(classificacao);

        if (!await repositorio.GuardarAsync(avaliacao, ct))
            return new Erro(TipoErro.Conflito, "Não foi possível alterar a avaliação.");

        return new AvaliacaoRegistada(avaliacao.Classificacao, avaliacao.CriadoEm);
    }

    /// <inheritdoc />
    public async Task<Resultado<AvaliacaoRegistada>> ObterMinhaAsync(Guid avaliadorId, Guid avaliadoId, CancellationToken ct)
    {
        // O par (avaliador, avaliado) identifica a avaliação (RF-F007-04); o avaliador é quem pede, por isso
        // ninguém consegue ler a avaliação dada por outra pessoa (P-22).
        var avaliacao = await repositorio.ObterPorParAsync(avaliadorId, avaliadoId, ct);

        if (avaliacao is null)
            return AvaliacaoDoAutorNaoEncontrada;

        return new AvaliacaoRegistada(avaliacao.Classificacao, avaliacao.CriadoEm);
    }

    /// <inheritdoc />
    public async Task<Resultado<ViagemEmComum>> ObterViagemEmComumAsync(Guid avaliadorId, Guid avaliadoId, CancellationToken ct)
    {
        // Ninguém se avalia a si próprio (RF-F007-03) e uma conta por confirmar não é pública: em ambos, 404.
        if (avaliadorId == avaliadoId || !await repositorio.UtilizadorConfirmadoAsync(avaliadoId, ct))
            return UtilizadorNaoEncontrado;

        var viagemId = await repositorio.ObterViagemConcluidaEmComumAsync(avaliadorId, avaliadoId, ct);

        if (viagemId is null)
            return new Erro(TipoErro.NaoEncontrado, "Não há uma viagem concluída em comum com este utilizador.");

        return new ViagemEmComum(viagemId.Value);
    }

    /// <inheritdoc />
    public async Task<Resultado<ResumoAvaliacoes>> ConsultarAsync(Guid utilizadorId, CancellationToken ct)
    {
        // Uma conta por confirmar não é pública: 404, como no perfil público (I112).
        if (!await repositorio.UtilizadorConfirmadoAsync(utilizadorId, ct)) return UtilizadorNaoEncontrado;

        // Só os valores recebidos: a resposta não leva a lista nem o autor de cada avaliação (I112, P-22).
        var recebidas = await repositorio.ListarClassificacoesAsync([utilizadorId], ct);

        // RF-F007-08 (D-023): média aritmética com 1 casa decimal, metades arredondadas para cima;
        // calculada em cada consulta, por isso reflete logo qualquer criação ou alteração (RF-F007-09).
        var media = CalculadoraDeClassificacao.Media(recebidas.Select(x => x.Classificacao));

        return new ResumoAvaliacoes(media, recebidas.Count);
    }
}
