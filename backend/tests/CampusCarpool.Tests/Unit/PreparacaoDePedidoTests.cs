using System.Reflection;
using CampusCarpool.Application.Abstractions.Integrations;
using CampusCarpool.Application.Abstractions.Persistence;
using CampusCarpool.Application.Comum;
using CampusCarpool.Application.Participacoes;
using CampusCarpool.Domain.Entities;
using Xunit;

namespace CampusCarpool.Tests.Unit;

/// <summary>
/// Regras da <see cref="PreparacaoDePedido"/> que não tinham teste (I112): texto dos pontos (P-20), ponto de destino
/// não encontrado pelos mapas e recolha igual ao destino pelas coordenadas (RF-F004-18).
/// </summary>
public sealed class PreparacaoDePedidoTests
{
    /// <summary>
    /// Repositório sem dados: todos os métodos devolvem o valor por omissão (em <c>ExisteAtivaAsync</c>, <c>false</c>:
    /// o passageiro ainda não tem pedido).
    /// </summary>
#pragma warning disable CA1852 // O DispatchProxy recusa tipos selados.
    public class RepositorioVazio : DispatchProxy
#pragma warning restore CA1852
    {
        protected override object? Invoke(MethodInfo? targetMethod, object?[]? args)
        {
            Type tipo = targetMethod!.ReturnType;

            // Só os métodos Task<bool> são usados aqui; os outros não são chamados.
            return tipo == typeof(Task<bool>) ? Task.FromResult(false) : null;
        }
    }

    /// <summary>Serviço de Mapas configurado que geocodifica pelo dicionário; um texto fora dele não é encontrado.</summary>
    private sealed class MapasPorDicionario(Dictionary<string, Coordenadas> locais) : IServicoMapasRotas
    {
        public bool Configurado => true;

        public Task<Coordenadas?> GeocodificarAsync(string texto, CancellationToken ct) =>
            Task.FromResult(locais.GetValueOrDefault(texto));

        public Task<ResultadoRota?> CalcularAsync(Coordenadas origem, Coordenadas destino, CancellationToken ct) =>
            throw new NotSupportedException("A preparação do pedido não calcula rotas.");

        public Task<MatrizRotas?> CalcularMatrizAsync(IReadOnlyList<Coordenadas> pontos, CancellationToken ct) =>
            throw new NotSupportedException("A preparação do pedido não calcula matrizes.");
    }

    /// <summary>Viagem ativa de amanhã, de Felgueiras ao Porto, com lugares livres.</summary>
    private static Viagem CriarViagem() => new()
    {
        CondutorId = Guid.NewGuid(),
        Origem = "Felgueiras",
        Destino = "Porto",
        OrigemLatitude = 41.3m,
        OrigemLongitude = -8.2m,
        DestinoLatitude = 41.1m,
        DestinoLongitude = -8.6m,
        PartidaEm = DateTime.UtcNow.AddDays(1),
        LugaresOferecidos = 2,
        LugaresDisponiveis = 2
    };

    /// <summary>Cria a preparação com o repositório vazio e os mapas indicados.</summary>
    private static PreparacaoDePedido CriarPreparacao(Dictionary<string, Coordenadas> locais) =>
        new(DispatchProxy.Create<IRepositorioParticipacoes, RepositorioVazio>(), new MapasPorDicionario(locais));

    [Theory]
    [InlineData(201, 0, "O ponto de recolha tem no máximo 200 caracteres.")]
    [InlineData(0, 201, "O ponto de destino tem no máximo 200 caracteres.")]
    [InlineData(0, -1, "O ponto de destino está vazio.")]
    /// <summary>
    /// P-20: a recolha ou o destino com mais de 200 caracteres, ou o destino só com espaços, são recusados com 400.
    /// Tamanho 0 quer dizer «ponto omitido»; -1 quer dizer «só espaços».
    /// </summary>
    public void I112_163_TextoDosPontosInvalido_DizQualOPonto(int recolha, int destino, string mensagem)
    {
        string? textoRecolha = recolha > 0 ? new string('r', recolha) : null;
        string? textoDestino = destino > 0 ? new string('d', destino) : destino < 0 ? "   " : null;

        Erro? erro = PreparacaoDePedido.ValidarTextoDosPontos(textoRecolha, textoDestino);

        Assert.Equal(new Erro(TipoErro.DadosInvalidos, mensagem), erro);
    }

    [Fact]
    /// <summary>P-20: 200 caracteres em cada ponto ainda são aceites (limite incluído).</summary>
    public void I112_164_TextoDosPontosCom200Caracteres_EAceite()
    {
        Assert.Null(PreparacaoDePedido.ValidarTextoDosPontos(new string('r', 200), new string('d', 200)));
    }

    [Fact]
    /// <summary>Os mapas não encontram o destino indicado: 422 «Ponto de destino não encontrado.».</summary>
    public async Task I112_165_DestinoNaoEncontradoPelosMapas_Da422()
    {
        var preparacao = CriarPreparacao(new Dictionary<string, Coordenadas>());

        Resultado<Participacao> resultado = await preparacao.PrepararAsync(
            CriarViagem(), Guid.NewGuid(), recolha: null, destino: "Lugar que não existe", default);

        Assert.Equal(new Erro(TipoErro.NaoProcessavel, "Ponto de destino não encontrado."), resultado.Erro);
    }

    [Fact]
    /// <summary>
    /// RF-F004-18: dois textos diferentes que os mapas põem no mesmo sítio são o mesmo local: 400 sem criar o pedido.
    /// </summary>
    public async Task I112_166_RecolhaEDestinoNasMesmasCoordenadas_Da400()
    {
        var mesmoSitio = new Coordenadas(41.2m, -8.4m);
        var preparacao = CriarPreparacao(new Dictionary<string, Coordenadas>
        {
            ["Estação de Lousada"] = mesmoSitio,
            ["Lousada, estação"] = mesmoSitio
        });

        Resultado<Participacao> resultado = await preparacao.PrepararAsync(
            CriarViagem(), Guid.NewGuid(), recolha: "Estação de Lousada", destino: "Lousada, estação", default);

        Assert.Equal(
            new Erro(TipoErro.DadosInvalidos, "A recolha e o destino não podem ser o mesmo local."),
            resultado.Erro);
    }
}
