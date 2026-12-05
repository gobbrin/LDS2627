using CampusCarpool.Application.Abstractions.Persistence;
using CampusCarpool.Application.Rotas;

namespace CampusCarpool.Application.Viagens;

/// <summary>Implementação de <see cref="IPesquisaService"/>.</summary>
public sealed class PesquisaService(IRepositorioViagens viagens, IConsultaViagensService consultas) : IPesquisaService
{
    /// <inheritdoc />
    public async Task<ResultadoPesquisa> PesquisarAsync(FiltroPesquisaViagens filtro, CancellationToken ct)
    {
        ArgumentNullException.ThrowIfNull(filtro);

        var pagina = await viagens.PesquisarAsync(filtro, DateTime.UtcNow, ct);

        // RF-F003-03 e RF-F003-04: pontos adicionais, nome e classificação média do condutor.
        var condutores = await consultas.CondutoresAsync(pagina.Viagens.Select(v => v.CondutorId).Distinct().ToList(), ct);

        var encontradas = pagina.Viagens
            .Select(v => Encontrada(v, condutores.GetValueOrDefault(v.CondutorId)))
            .ToList();

        return new ResultadoPesquisa(pagina.Total, filtro.Pagina, filtro.Tamanho, encontradas);
    }

    /// <summary>Monta uma viagem dos resultados da pesquisa (RF-F003-02 a RF-F003-04).</summary>
    /// <param name="v">Viagem encontrada.</param>
    /// <param name="condutor">Nome e classificação média do condutor; <c>null</c> se não existir.</param>
    /// <returns>
    /// A viagem com a distância e a duração da rota atual, como no detalhe: a distância já acompanha a rota
    /// (<c>Viagem.DistanciaKm</c>) e a duração é a soma dos troços da rota guardada. Sem rota guardada (por recalcular),
    /// a duração é a da criação ou da última alteração. A duração de P-04 (conclusão automática) não muda.
    /// </returns>
    private static ViagemEncontrada Encontrada(ViagemPesquisada v, CondutorViagem? condutor)
    {
        // Lê a rota guardada uma só vez, sem chamar os mapas.
        var resumo = RotaGuardada.ResumoParaPesquisa(v.RotaPontos);

        return new ViagemEncontrada(
            v.Id,
            v.Origem,
            v.Destino,
            v.PartidaEm,
            v.LugaresDisponiveis,
            v.DistanciaKm,
            resumo?.DuracaoMinutos ?? v.DuracaoMinutos,
            resumo?.Adicionais ?? 0,
            condutor);
    }
}
