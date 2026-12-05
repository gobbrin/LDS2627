using System.Security.Claims;
using CampusCarpool.Api.Controllers;
using CampusCarpool.Application.Abstractions.Integrations;
using CampusCarpool.Application.Rotas;
using CampusCarpool.Application.Viagens;
using CampusCarpool.Domain.Entities;
using CampusCarpool.Domain.Enums;
using CampusCarpool.Infrastructure.Persistence;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace CampusCarpool.Tests.Integration;

/// <summary>Consultas de viagens (A7 / G20; AD-003 §5.1): quem consulta uma viagem e o que vê.</summary>
/// <remarks>SQLite em memória; o controller é criado diretamente, sem Serviço de Mapas (nada aqui o usa).</remarks>
public sealed class ConsultasViagemTests : IDisposable
{
    private readonly SqliteConnection ligacao = new("Data Source=:memory:");
    private readonly CampusCarpoolDbContext db;
    private readonly Utilizador condutor = NovoUtilizador("Condutora");
    private readonly Utilizador passageiro = NovoUtilizador("Passageiro");
    private readonly Utilizador pendente = NovoUtilizador("Pendente");
    private readonly Utilizador outro = NovoUtilizador("Outro");

    public ConsultasViagemTests()
    {
        ligacao.Open();
        db = new CampusCarpoolDbContext(new DbContextOptionsBuilder<CampusCarpoolDbContext>().UseBaseDeTeste(ligacao).Options);
        db.Database.CriarEsquemaDeTeste();
        db.AddRange(condutor, passageiro, pendente, outro);
        db.SaveChanges();
    }

    public void Dispose()
    {
        db.Dispose();
        ligacao.Dispose();
    }

    private static Utilizador NovoUtilizador(string nome) =>
        new() { Nome = nome, Email = $"{Guid.NewGuid():N}@estg.ipp.pt", EmailConfirmado = true };

    private async Task<Viagem> CriarViagem(EstadoViagem estado = EstadoViagem.Ativa, int lugaresDisponiveis = 2)
    {
        var viagem = new Viagem
        {
            CondutorId = condutor.Id,
            Origem = "Porto",
            Destino = "Braga",
            DestinoLatitude = 41.55m,
            PartidaEm = DateTime.UtcNow.AddDays(1),
            LugaresOferecidos = 3,
            LugaresDisponiveis = lugaresDisponiveis,
            Estado = estado
        };
        db.Viagens.Add(viagem);
        db.Participacoes.AddRange(
            new Participacao { AceiteEm = DateTime.UtcNow, ViagemId = viagem.Id, PassageiroId = passageiro.Id, Estado = EstadoParticipacao.Aceite, Recolha = "Maia", RecolhaLatitude = 41.23m, RecolhaLongitude = -8.62m },
            new Participacao { ViagemId = viagem.Id, PassageiroId = pendente.Id, Estado = EstadoParticipacao.Pendente, Destino = "Trofa", DestinoLatitude = 41.34m, DestinoLongitude = -8.56m });
        await db.SaveChangesAsync();
        return viagem;
    }

    private static readonly IServicoMapasRotas Mapas = new MapasFalsos().CriarServico(configurado: false);

    private ViagensController Controller(Guid utilizadorId) => new(
        ServicosDeTeste.CriarViagens(db, Mapas),
        ServicosDeTeste.CriarSimulacoesDeAlteracao(db, Mapas),
        ServicosDeTeste.CriarCicloDeVida(db))
    {
        ControllerContext = new ControllerContext
        {
            HttpContext = new DefaultHttpContext
            {
                User = new ClaimsPrincipal(new ClaimsIdentity(
                    [new Claim(ClaimTypes.NameIdentifier, utilizadorId.ToString())], "Teste"))
            }
        }
    };

    [Theory]
    [InlineData(EstadoViagem.Indisponibilizada, 2)]
    [InlineData(EstadoViagem.Concluida, 2)]
    [InlineData(EstadoViagem.Ativa, 0)]
    /// <summary>A7: outro utilizador só consulta uma viagem pesquisável; condutor e quem tem pedido consultam sempre.</summary>
    public async Task I110_46_ViagemNaoPesquisavel_SoParaOCondutorEQuemTemPedido(EstadoViagem estado, int lugares)
    {
        var viagem = await CriarViagem(estado, lugares);

        RespostasDeErro.AssertErro(await Controller(outro.Id).Consultar(viagem.Id, default), 404, "Viagem não encontrada.");
        Assert.IsType<OkObjectResult>(await Controller(condutor.Id).Consultar(viagem.Id, default));
        Assert.IsType<OkObjectResult>(await Controller(passageiro.Id).Consultar(viagem.Id, default));
        Assert.IsType<OkObjectResult>(await Controller(pendente.Id).Consultar(viagem.Id, default));
    }

    [Fact]
    /// <summary>
    /// A7 / RF-F004-06: uma viagem ativa que já partiu continua invisível a quem não participa (404), mas a mensagem
    /// diz o motivo; o condutor e quem tem pedido continuam a consultar.
    /// </summary>
    public async Task I112_158_ViagemQueJaPartiu_QuemNaoParticipaRecebeOMotivo()
    {
        var viagem = await CriarViagem();
        viagem.PartidaEm = DateTime.UtcNow.AddMinutes(-5);
        await db.SaveChangesAsync();

        RespostasDeErro.AssertErro(
            await Controller(outro.Id).Consultar(viagem.Id, default), 404, "Esta viagem já partiu e já não aceita pedidos.");
        Assert.IsType<OkObjectResult>(await Controller(condutor.Id).Consultar(viagem.Id, default));
        Assert.IsType<OkObjectResult>(await Controller(passageiro.Id).Consultar(viagem.Id, default));
    }

    private static T Campo<T>(object? resposta, string nome) =>
        (T)resposta!.GetType().GetProperty(nome)!.GetValue(resposta)!;

    private async Task<Viagem> CriarViagemComRotaEAvaliacoes()
    {
        var viagem = await CriarViagem();
        var outraViagem = new Viagem { DestinoLatitude = 41.55m, LugaresOferecidos = 3, LugaresDisponiveis = 3, CondutorId = condutor.Id, Origem = "A", Destino = "B", PartidaEm = DateTime.UtcNow.AddDays(-5), Estado = EstadoViagem.Concluida };
        db.Viagens.Add(outraViagem);
        db.Avaliacoes.AddRange(
            new Avaliacao { ViagemId = outraViagem.Id, AvaliadorId = passageiro.Id, AvaliadoId = condutor.Id, Classificacao = 5 },
            new Avaliacao { ViagemId = outraViagem.Id, AvaliadorId = pendente.Id, AvaliadoId = condutor.Id, Classificacao = 4 });

        var origem = new PontoRota(null, TiposPontoRota.Origem, "Porto", new Coordenadas(41.15m, -8.61m));
        var recolha = new PontoRota(Guid.NewGuid(), TiposPontoRota.Recolha, "Maia", new Coordenadas(41.23m, -8.62m));
        var destino = new PontoRota(null, TiposPontoRota.DestinoViagem, "Braga", new Coordenadas(41.55m, -8.42m));
        viagem.RotaPontos = RotaGuardada.Serializar(new ResultadoRotaComPontos(
            [origem, recolha, destino],
            [new SegmentoRota(origem, recolha, 10m, 10), new SegmentoRota(recolha, destino, 20m, 20)],
            30m,
            30));
        await db.SaveChangesAsync();
        return viagem;
    }

    [Fact]
    /// <summary>RF-F003-03, RF-F003-04, RF-F003-06 / DEF-BE-011: nome e média do condutor e número de pontos adicionais.</summary>
    public async Task I110_48_DetalhesEPesquisa_TrazemOCondutorEOsPontosAdicionais()
    {
        var viagem = await CriarViagemComRotaEAvaliacoes();

        var detalhes = Assert.IsType<OkObjectResult>(await Controller(outro.Id).Consultar(viagem.Id, default)).Value!;
        var condutorDetalhes = Campo<CondutorViagem>(detalhes, "Condutor");
        Assert.Equal("Condutora", condutorDetalhes.Nome);
        Assert.Equal(4.5m, condutorDetalhes.ClassificacaoMedia);
        Assert.Equal(1, Campo<int>(detalhes, "PontosAdicionais"));

        var pesquisa = Assert.IsType<OkObjectResult>(await ServicosDeTeste.CriarPesquisaController(db).Pesquisar(null, null, null, null)).Value!;
        var resultado = Assert.Single(Assert.IsType<ResultadoPesquisa>(pesquisa).Viagens);
        Assert.Equal(condutorDetalhes, Campo<CondutorViagem>(resultado, "Condutor"));
        Assert.Equal(1, Campo<int>(resultado, "PontosAdicionais"));
    }

    [Fact]
    /// <summary>
    /// P-11: os detalhes trazem os lugares oferecidos ao lado dos disponíveis, para o ecrã de alteração não depender
    /// da lista paginada das viagens do condutor (uma viagem fora da 1.ª página não se conseguia alterar).
    /// </summary>
    public async Task I112_126_Detalhes_TrazemOsLugaresOferecidos()
    {
        // 3 lugares oferecidos e um passageiro aceite: ficam 2 disponíveis.
        var viagem = await CriarViagem(lugaresDisponiveis: 2);

        var detalhes = Assert.IsType<DetalhesViagem>(
            Assert.IsType<OkObjectResult>(await Controller(condutor.Id).Consultar(viagem.Id, default)).Value);

        Assert.Equal(3, detalhes.LugaresOferecidos);
        Assert.Equal(2, detalhes.LugaresDisponiveis);
    }

    [Fact]
    /// <summary>
    /// RF-F004-06, RF-F004-14: o detalhe traz o pedido pendente ou aceite de quem consulta (<c>minhaParticipacao</c>);
    /// um pedido rejeitado ou cancelado, a falta de pedido e o condutor dão <c>null</c>. Os clientes deixam de procurar o
    /// pedido no histórico e só pedem os passageiros com o pedido aceite (P-13).
    /// </summary>
    public async Task I112_127_Detalhes_TrazemOPedidoAtivoDeQuemConsulta()
    {
        var viagem = await CriarViagem();
        // O pedido cancelado é o caso que os clientes provocam ao cancelar (RF-F004-15): deixa de ser «o meu pedido».
        var cancelou = NovoUtilizador("Cancelou");
        db.Add(cancelou);
        db.Participacoes.AddRange(
            new Participacao { ViagemId = viagem.Id, PassageiroId = outro.Id, Estado = EstadoParticipacao.Rejeitada, Recolha = "Maia", RecolhaLatitude = 41.23m, RecolhaLongitude = -8.62m },
            new Participacao { ViagemId = viagem.Id, PassageiroId = cancelou.Id, Estado = EstadoParticipacao.Cancelada, Recolha = "Maia", RecolhaLatitude = 41.23m, RecolhaLongitude = -8.62m });
        await db.SaveChangesAsync();
        Assert.Null((await DetalhesPara(cancelou.Id, viagem.Id)).MinhaParticipacao);

        var aceite = await DetalhesPara(passageiro.Id, viagem.Id);
        Assert.Equal("Aceite", aceite.MinhaParticipacao?.Estado);
        Assert.Equal(db.Participacoes.Single(p => p.PassageiroId == passageiro.Id).Id, aceite.MinhaParticipacao?.Id);

        Assert.Equal("Pendente", (await DetalhesPara(pendente.Id, viagem.Id)).MinhaParticipacao?.Estado);
        Assert.Null((await DetalhesPara(outro.Id, viagem.Id)).MinhaParticipacao);
        Assert.Null((await DetalhesPara(condutor.Id, viagem.Id)).MinhaParticipacao);
    }

    [Fact]
    /// <summary>
    /// RF-F002-12, RF-F004-19, P-16: concluir a viagem cancela os pendentes e mantém os aceites; o aceite continua a ver o
    /// seu pedido como <c>Aceite</c> no detalhe. Os clientes usam-no para avaliar e para não oferecer «Cancelar» a um
    /// aceite de uma viagem que já partiu (RF-F004-16).
    /// </summary>
    public async Task I112_128_Detalhes_ViagemConcluida_OAceiteContinuaAceite()
    {
        var viagem = await CriarViagem();
        // Só se conclui uma viagem que já partiu.
        viagem.PartidaEm = DateTime.UtcNow.AddHours(-2);
        var pendentes = db.Participacoes.Where(p => p.ViagemId == viagem.Id && p.Estado == EstadoParticipacao.Pendente).ToList();
        viagem.Concluir(DateTime.UtcNow, pendentes);
        await db.SaveChangesAsync();

        Assert.Equal("Aceite", (await DetalhesPara(passageiro.Id, viagem.Id)).MinhaParticipacao?.Estado);
        Assert.Null((await DetalhesPara(pendente.Id, viagem.Id)).MinhaParticipacao);
    }

    // Consulta o detalhe como o utilizador indicado e devolve o DTO da resposta 200.
    private async Task<DetalhesViagem> DetalhesPara(Guid utilizadorId, Guid viagemId) =>
        Assert.IsType<DetalhesViagem>(
            Assert.IsType<OkObjectResult>(await Controller(utilizadorId).Consultar(viagemId, default)).Value);

    [Fact]
    /// <summary>RF-F003-07 / DEF-BE-012, P-13: só o condutor e os aceites veem os passageiros e os pontos.</summary>
    public async Task I110_49_Passageiros_SoParaOCondutorEOsAceites()
    {
        var viagem = await CriarViagem();

        var lista = Assert.IsType<OkObjectResult>(await Controller(condutor.Id).ListarPassageiros(viagem.Id, default)).Value!;
        var passageiroListado = Assert.Single((System.Collections.IEnumerable)lista);
        Assert.Equal("Passageiro", Campo<string>(passageiroListado, "Nome"));
        Assert.Equal("Maia", Campo<string>(passageiroListado, "Recolha"));

        Assert.IsType<OkObjectResult>(await Controller(passageiro.Id).ListarPassageiros(viagem.Id, default));
        RespostasDeErro.AssertErro(await Controller(pendente.Id).ListarPassageiros(viagem.Id, default), 403, "Não tens permissão para ver os passageiros desta viagem.");
        RespostasDeErro.AssertErro(await Controller(outro.Id).ListarPassageiros(viagem.Id, default), 403, "Não tens permissão para ver os passageiros desta viagem.");
        RespostasDeErro.AssertErro(await Controller(condutor.Id).ListarPassageiros(Guid.NewGuid(), default), 404, "Viagem não encontrada.");
    }

    [Fact]
    /// <summary>RF-F004-08 / DEF-BE-016: os pedidos pendentes da viagem, só para o condutor.</summary>
    public async Task I110_50_PedidosPendentes_SoParaOCondutor()
    {
        var viagem = await CriarViagem();

        var lista = Assert.IsType<OkObjectResult>(await Controller(condutor.Id).ListarPedidosPendentes(viagem.Id, default)).Value!;
        var pedido = Assert.Single((System.Collections.IEnumerable)lista);
        Assert.Equal("Pendente", Campo<string>(pedido, "Nome"));
        Assert.Equal("Trofa", Campo<string>(pedido, "Destino"));

        RespostasDeErro.AssertErro(await Controller(passageiro.Id).ListarPedidosPendentes(viagem.Id, default), 403, "Não tens permissão para gerir esta viagem.");
        RespostasDeErro.AssertErro(await Controller(condutor.Id).ListarPedidosPendentes(Guid.NewGuid(), default), 404, "Viagem não encontrada.");
    }

    [Fact]
    /// <summary>RF-F002-15 / DEF-BE-010: só as viagens ativas do próprio condutor, com os lugares disponíveis.</summary>
    public async Task I110_51_MinhasViagens_SoAsAtivasDoCondutor()
    {
        var ativa = await CriarViagem(lugaresDisponiveis: 1);
        await CriarViagem(EstadoViagem.Indisponibilizada);

        // D-4: a lista vem paginada ({ total, pagina, tamanho, viagens }).
        var pagina = Assert.IsType<PaginaViagensDoCondutor>(
            Assert.IsType<OkObjectResult>(await Controller(condutor.Id).ListarMinhas(1, 20, default)).Value);
        var viagem = Assert.Single(pagina.Viagens);
        Assert.Equal(1, pagina.Total);
        Assert.Equal(ativa.Id, viagem.Id);
        Assert.Equal(1, viagem.LugaresDisponiveis);

        var doOutro = Assert.IsType<PaginaViagensDoCondutor>(
            Assert.IsType<OkObjectResult>(await Controller(outro.Id).ListarMinhas(1, 20, default)).Value);
        Assert.Empty(doOutro.Viagens);
        Assert.Equal(0, doOutro.Total);
    }

    [Theory]
    [InlineData("Famalicao", null)]
    [InlineData("FAMALICÃO", null)]
    [InlineData("famalicão", null)]
    [InlineData(null, "acores")]
    [InlineData(null, "AÇORES")]
    /// <summary>P-12 / D-009 (B4): a pesquisa não distingue maiúsculas nem acentos.</summary>
    public async Task I110_52_Pesquisa_NaoDistingueMaiusculasNemAcentos(string? origem, string? destino)
    {
        db.Viagens.Add(new Viagem
        {
            DestinoLatitude = 41.55m,
            CondutorId = condutor.Id,
            Origem = "Vila Nova de Famalicão",
            Destino = "Ponta Delgada, Açores",
            PartidaEm = DateTime.UtcNow.AddDays(1),
            LugaresOferecidos = 3,
            LugaresDisponiveis = 3
        });
        await db.SaveChangesAsync();

        var resposta = Assert.IsType<OkObjectResult>(await ServicosDeTeste.CriarPesquisaController(db).Pesquisar(origem, destino, null, null)).Value!;

        Assert.Equal(1, Campo<int>(resposta, "Total"));
    }

    [Fact]
    /// <summary>P-12: a alteração de uma viagem atualiza o texto usado na pesquisa.</summary>
    public async Task I110_53_AlterarOrigem_AtualizaOTextoDePesquisa()
    {
        var viagem = await CriarViagem();
        viagem.Origem = "Guimarães";
        await db.SaveChangesAsync();

        var resposta = Assert.IsType<OkObjectResult>(await ServicosDeTeste.CriarPesquisaController(db).Pesquisar("guimaraes", null, null, null)).Value!;

        Assert.Equal(1, Campo<int>(resposta, "Total"));
    }

    [Fact]
    /// <summary>RF-F005-08 / DEF-BE-018: uma entrada por interlocutor, com a última mensagem, e nada de terceiros.</summary>
    public async Task I110_58_ListaDeConversas_UmaEntradaPorInterlocutor()
    {
        var agora = DateTime.UtcNow;
        db.Mensagens.AddRange(
            new Mensagem { RemetenteId = condutor.Id, DestinatarioId = passageiro.Id, Conteudo = "primeira", EnviadoEm = agora.AddMinutes(-30) },
            new Mensagem { RemetenteId = passageiro.Id, DestinatarioId = condutor.Id, Conteudo = "resposta", EnviadoEm = agora.AddMinutes(-20) },
            new Mensagem { RemetenteId = pendente.Id, DestinatarioId = condutor.Id, Conteudo = "mais recente", EnviadoEm = agora.AddMinutes(-10) },
            new Mensagem { RemetenteId = pendente.Id, DestinatarioId = outro.Id, Conteudo = "de terceiros", EnviadoEm = agora });
        await db.SaveChangesAsync();

        // I112: o repositório devolve as mensagens e o serviço monta o resumo.
        var conversas = (await new CampusCarpool.Application.Comunicacao.MensagemService(
                new CampusCarpool.Infrastructure.Repositories.RepositorioMensagens(db),
                new CampusCarpool.Infrastructure.Repositories.RepositorioUtilizadores(db),
                ServicosDeTeste.CriarNotificacoes(db),
                new CampusCarpool.Infrastructure.Persistence.UnidadeDeTrabalhoEfCore(db))
            .ListarConversasAsync(condutor.Id, 1, 20, default)).Conversas;

        Assert.Equal(2, conversas.Count);
        Assert.Equal("Pendente", conversas[0].OutroUtilizadorNome);
        Assert.Equal("mais recente", conversas[0].UltimaMensagem);
        Assert.Equal("Passageiro", conversas[1].OutroUtilizadorNome);
        Assert.Equal("resposta", conversas[1].UltimaMensagem);
    }

    [Fact]
    public async Task I110_47_ViagemPesquisavel_QualquerUtilizadorConsulta()
    {
        var viagem = await CriarViagem();

        Assert.IsType<OkObjectResult>(await Controller(outro.Id).Consultar(viagem.Id, default));
    }

    [Fact]
    /// <summary>
    /// RF-F003-02 (desenho A, decisão 1 de 01/12): a pesquisa devolve a duração total da rota guardada, como o detalhe,
    /// para bater certo com a distância da rota atual; sem rota guardada, a duração da criação (P-04). A duração de
    /// P-04 na viagem não muda.
    /// </summary>
    public async Task I112_157_Pesquisa_DuracaoDaRotaGuardada_ComADaViagemComoReserva()
    {
        // Formato da I112: a rota com a recolha (10 + 20 min); a criação tinha 25 min.
        var comRota = await CriarViagemComRotaEAvaliacoes();
        comRota.DuracaoMinutos = 25;

        // Formato antigo (só a lista de pontos): 15 + 25 min.
        var antiga = await CriarViagem();
        antiga.DuracaoMinutos = 25;
        antiga.RotaPontos =
            "[{\"ordem\":0,\"tipo\":\"Origem\",\"participacaoId\":null,\"local\":\"Porto\",\"latitude\":41.15,\"longitude\":-8.61," +
            "\"adicional\":false,\"distanciaKm\":0,\"duracaoMinutos\":0}," +
            "{\"ordem\":1,\"tipo\":\"Recolha\",\"participacaoId\":\"" + Guid.NewGuid() + "\",\"local\":\"Maia\",\"latitude\":41.23," +
            "\"longitude\":-8.62,\"adicional\":true,\"distanciaKm\":12,\"duracaoMinutos\":15}," +
            "{\"ordem\":2,\"tipo\":\"DestinoViagem\",\"participacaoId\":null,\"local\":\"Braga\",\"latitude\":41.55," +
            "\"longitude\":-8.42,\"adicional\":false,\"distanciaKm\":40,\"duracaoMinutos\":25}]";

        // Rota por recalcular: fica a duração da criação.
        var semRota = await CriarViagem();
        semRota.DuracaoMinutos = 25;
        await db.SaveChangesAsync();

        var pesquisa = Assert.IsType<OkObjectResult>(await ServicosDeTeste.CriarPesquisaController(db).Pesquisar(null, null, null, null)).Value!;
        var viagens = Assert.IsType<ResultadoPesquisa>(pesquisa).Viagens;

        Assert.Equal(30, viagens.Single(v => v.Id == comRota.Id).DuracaoMinutos);
        Assert.Equal(40, viagens.Single(v => v.Id == antiga.Id).DuracaoMinutos);
        Assert.Equal(1, viagens.Single(v => v.Id == antiga.Id).PontosAdicionais);
        Assert.Equal(25, viagens.Single(v => v.Id == semRota.Id).DuracaoMinutos);

        // A mesma duração que o detalhe mostra.
        var detalhes = Assert.IsType<OkObjectResult>(await Controller(outro.Id).Consultar(comRota.Id, default)).Value!;
        Assert.Equal(30, Campo<int?>(detalhes, "DuracaoMinutos"));

        // A duração da conclusão automática (P-04) continua a da criação.
        db.ChangeTracker.Clear();
        Assert.Equal(25, (await db.Viagens.SingleAsync(v => v.Id == comRota.Id)).DuracaoMinutos);
    }
}
