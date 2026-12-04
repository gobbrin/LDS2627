using CampusCarpool.Application.Abstractions.Integrations;
using CampusCarpool.Domain.Entities;

namespace AnfitriaoTestes;

/// <summary>
/// Linha da rota falsa, no lugar da HERE (RF-F008-07): passa pelos pontos pedidos, pela ordem, e junta a meio de
/// cada troço um ponto ligeiramente desviado, para a linha nunca ser uma reta.
/// </summary>
/// <remarks>
/// Assim cada viagem tem a sua linha, que muda quando os pontos mudam (por exemplo, com a recolha de um passageiro
/// aceite). ST-WEB-F008-06 pode então provar que o condutor e um terceiro recebem a mesma linha da mesma viagem. Não
/// faz pedidos à rede e não usa nenhuma chave; a HERE real fica para a verificação manual (README do e2e).
/// </remarks>
public sealed class LinhaPelosPontos : IServicoGeometriaRotas
{
    // Desvio do ponto do meio de cada troço, em graus de latitude (cerca de 100 m).
    private const decimal Desvio = 0.001m;

    /// <summary>Sempre configurada: os testes nunca ficam sem linha por falta de chave.</summary>
    public bool Configurado => true;

    /// <summary>Devolve a linha que passa por todos os pontos, com um ponto desviado a meio de cada troço.</summary>
    /// <param name="pontos">Origem, paragens e destino, pela ordem da rota (pelo menos dois).</param>
    /// <param name="ct">Cancelamento (não usado: a resposta é imediata).</param>
    /// <returns>Os pontos pedidos e, entre cada dois, o ponto do meio desviado para norte.</returns>
    public Task<IReadOnlyList<Coordenadas>?> CalcularLinhaAsync(IReadOnlyList<Coordenadas> pontos, CancellationToken ct)
    {
        var linha = new List<Coordenadas> { pontos[0] };

        for (int i = 1; i < pontos.Count; i++)
        {
            Coordenadas anterior = pontos[i - 1];
            Coordenadas seguinte = pontos[i];
            var meio = new Coordenadas(
                (anterior.Latitude + seguinte.Latitude) / 2 + Desvio,
                (anterior.Longitude + seguinte.Longitude) / 2);
            linha.Add(meio);
            linha.Add(seguinte);
        }

        return Task.FromResult<IReadOnlyList<Coordenadas>?>(linha);
    }
}
