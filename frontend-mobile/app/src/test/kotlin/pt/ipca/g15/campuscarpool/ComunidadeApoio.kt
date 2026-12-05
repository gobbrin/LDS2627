package pt.ipca.g15.campuscarpool

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CompletableDeferred
import pt.ipca.g15.campuscarpool.data.remote.AlteracaoAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.AvisoDaViagem
import pt.ipca.g15.campuscarpool.data.remote.BilheteHub
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.NovaAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.NovaMensagem
import pt.ipca.g15.campuscarpool.data.remote.NovoAviso
import pt.ipca.g15.campuscarpool.data.remote.PaginaConversas
import pt.ipca.g15.campuscarpool.data.remote.PaginaHistorico
import pt.ipca.g15.campuscarpool.data.remote.PaginaNotificacoes
import pt.ipca.g15.campuscarpool.data.remote.PaginaPesquisa
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.PedidoASimular
import pt.ipca.g15.campuscarpool.data.remote.PedidoCriado
import pt.ipca.g15.campuscarpool.data.remote.PedidoNovo
import pt.ipca.g15.campuscarpool.data.remote.PontosDoPedido
import pt.ipca.g15.campuscarpool.data.remote.ResumoAvaliacoes
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.data.remote.Simulacao
import pt.ipca.g15.campuscarpool.data.remote.TokenDispositivo
import pt.ipca.g15.campuscarpool.data.remote.ViagemEmComum
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.PerfilPublico
import retrofit2.Response

/** O mesmo conversor da aplicação (`GsonConverterFactory.create()` usa um Gson simples). */
private val gson = Gson()

/**
 * Objeto da API a partir do JSON em texto, lido com o Gson como o Retrofit faria: os testes
 * usam respostas no formato da API v06 e provam também os nomes dos campos das classes.
 */
internal inline fun <reified T> daApi(texto: String): T = Gson().fromJson(texto, T::class.java)

/** Lista de objetos da API a partir de um array JSON em texto. */
internal inline fun <reified T> listaDaApi(texto: String): List<T> =
    Gson().fromJson(texto, TypeToken.getParameterized(List::class.java, T::class.java).type)

/** Corpo enviado tal como sai para a rede (o Gson omite os campos a null). */
private fun comoJson(corpo: Any): JsonObject = gson.toJsonTree(corpo).asJsonObject

internal const val CONDUTOR = "C"
internal const val PASSAGEIRO = "P"

/** Texto do 409 do backend ao cancelar um aceite depois da partida (RF-F004-16, RC24-D2). */
internal const val NAO_CANCELAVEL =
    "A participação aceite só pode ser cancelada até à hora de partida."

/** Detalhe de viagem ativa do condutor `C`, com 2 lugares. */
internal val detalheComunidade: DetalhesViagem = daApi(
    "{\"id\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
        "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"estado\":\"Ativa\",\"lugaresDisponiveis\":2," +
        "\"condutorId\":\"$CONDUTOR\",\"condutor\":{\"id\":\"$CONDUTOR\",\"nome\":\"Carla\"," +
        "\"classificacaoMedia\":null},\"pontosAdicionais\":0,\"estimativaCusto\":null," +
        "\"estimativaIndisponivelMotivo\":null}"
)

/** Histórico vazio (página 1 de 20), no formato de `GET /historico`. */
internal fun historicoComPedidos(pedidos: String = "", total: Int = 0): PaginaHistorico = daApi(
    "{\"pagina\":1,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":0," +
        "\"viagensComoPassageiro\":0,\"pedidosEfetuados\":$total,\"pedidosRecebidos\":0," +
        "\"notificacoes\":0,\"avisos\":0},\"viagensComoCondutor\":[]," +
        "\"viagensComoPassageiro\":[],\"pedidosEfetuados\":[$pedidos],\"pedidosRecebidos\":[]," +
        "\"notificacoes\":[],\"avisos\":[]}"
)

/** Simulação mínima com `rotaSimulada` opcional (texto JSON da rota ou `null`). */
internal fun simulacaoDaApi(extra: String = "", rota: String = "null"): Simulacao = daApi(
    "{\"distanciaOriginalKm\":20.0,\"duracaoOriginalMinutos\":20,\"distanciaSimuladaKm\":22.5," +
        "\"duracaoSimuladaMinutos\":24,\"desvioDistanciaKm\":2.5,\"desvioDuracaoMinutos\":4," +
        "\"rotaSimulada\":$rota$extra}"
)

/**
 * ComunidadeApi controlada pelo teste, sem rede: cada pedido fica em `pedidos` (método e
 * caminho) e os corpos enviados em `corpos`, já em JSON (como sairiam para a rede); as respostas
 * mudam-se nas propriedades.
 */
internal class ComunidadeApiFalsa : ComunidadeApi {
    val pedidos = mutableListOf<String>()
    val corpos = mutableListOf<JsonObject>()
    var detalheResposta: Response<DetalhesViagem> = Response.success(detalheComunidade)
    var rotaResposta: Response<RotaDaViagem> =
        Response.success(daApi("{\"pontosOrdenados\":[],\"geometriaAproximada\":false}"))
    var historicoResposta: Response<PaginaHistorico> = Response.success(historicoComPedidos())
    var pendentesResposta: Response<List<PassageiroDaViagem>> = Response.success(emptyList())
    var passageirosResposta: Response<List<PassageiroDaViagem>> = Response.success(emptyList())
    var simularResposta: Response<Simulacao> = Response.success(simulacaoDaApi())
    var conversasResposta: Response<PaginaConversas> =
        Response.success(daApi("{\"total\":0,\"pagina\":1,\"tamanho\":20,\"conversas\":[]}"))
    var pesquisaResposta: Response<PaginaPesquisa> =
        Response.success(daApi("{\"total\":0,\"pagina\":1,\"tamanho\":20,\"viagens\":[]}"))
    val mensagensPorCursor = mutableMapOf<String, Response<List<MensagemIndividual>>>()
    var mensagensResposta: Response<List<MensagemIndividual>> = Response.success(emptyList())
    var esperaAoLerMensagens: CompletableDeferred<Unit>? = null
    var esperaAoEnviarMensagem: CompletableDeferred<Unit>? = null
    var avisosResposta: Response<List<AvisoDaViagem>> = Response.success(emptyList())
    var notificacoesResposta: Response<PaginaNotificacoes> = Response.success(
        daApi("{\"itens\":[],\"pagina\":1,\"totalPaginas\":0,\"naoLidas\":0}")
    )
    var bilheteResposta: Response<BilheteHub> =
        Response.success(BilheteHub("b-1", "2099-01-01T00:00:30Z"))
    var minhaAvaliacaoResposta: Response<AvaliacaoRegistada> = erroDaApi(404, "Sem avaliação.")
    var avaliarResposta: Response<AvaliacaoRegistada> =
        Response.success(201, AvaliacaoRegistada(4, "2026-11-20T10:00:00Z"))
    var viagemEmComumResposta: Response<ViagemEmComum> =
        erroDaApi(404, "Não há uma viagem concluída em comum com este utilizador.")
    var resumoResposta: Response<ResumoAvaliacoes> = Response.success(ResumoAvaliacoes(4.0, 1))

    /** Resposta a aceitar, rejeitar e cancelar (por omissão 204, sem corpo). */
    var decidirResposta: Response<Unit> = Response.success<Unit>(204, null)

    override suspend fun pesquisar(filtro: Map<String, String>): Response<PaginaPesquisa> {
        pedidos += "GET pesquisa/viagens $filtro"
        return pesquisaResposta
    }

    override suspend fun detalhe(id: String): Response<DetalhesViagem> {
        pedidos += "GET viagens/$id"
        return detalheResposta
    }

    /** Se não for null, `rota` espera por ele antes de responder (a rota fica a carregar). */
    var esperaNaRota: CompletableDeferred<Unit>? = null

    override suspend fun rota(id: String): Response<RotaDaViagem> {
        pedidos += "GET rotas/viagens/$id"
        esperaNaRota?.await()
        return rotaResposta
    }

    override suspend fun historico(pagina: Int, tamanho: Int): Response<PaginaHistorico> {
        pedidos += "GET historico?pagina=$pagina&tamanho=$tamanho"
        return historicoResposta
    }

    override suspend fun pedir(dados: PedidoNovo): Response<PedidoCriado> {
        pedidos += "POST pedidos"
        corpos += comoJson(dados)
        return Response.success(201, PedidoCriado("R9", "Pendente"))
    }

    override suspend fun pendentes(id: String): Response<List<PassageiroDaViagem>> {
        pedidos += "GET viagens/$id/pedidos"
        return pendentesResposta
    }

    override suspend fun passageiros(id: String): Response<List<PassageiroDaViagem>> {
        pedidos += "GET viagens/$id/passageiros"
        return passageirosResposta
    }

    override suspend fun simular(id: String, dados: PedidoASimular): Response<Simulacao> {
        pedidos += "POST viagens/$id/simulacao"
        corpos += comoJson(dados)
        return simularResposta
    }

    override suspend fun simularPedido(id: String, dados: PontosDoPedido): Response<Simulacao> {
        pedidos += "POST viagens/$id/simular-pedido"
        corpos += comoJson(dados)
        return simularResposta
    }

    override suspend fun decidir(id: String, acao: String): Response<Unit> {
        pedidos += "POST participacoes/$id/$acao"
        return decidirResposta
    }

    override suspend fun conversas(pagina: Int, tamanho: Int): Response<PaginaConversas> {
        pedidos += "GET mensagens/conversas?pagina=$pagina&tamanho=$tamanho"
        return conversasResposta
    }

    override suspend fun mensagens(
        id: String,
        antesDe: String?,
        tamanho: Int
    ): Response<List<MensagemIndividual>> {
        pedidos += "GET mensagens/conversa/$id" + (antesDe?.let { "?antesDe=$it" } ?: "")
        val resposta = antesDe?.let { mensagensPorCursor[it] } ?: mensagensResposta
        esperaAoLerMensagens?.await()
        return resposta
    }

    override suspend fun mensagem(dados: NovaMensagem): Response<MensagemIndividual> {
        pedidos += "POST mensagens"
        corpos += comoJson(dados)
        esperaAoEnviarMensagem?.await()
        return Response.success(
            201,
            MensagemIndividual("M9", PASSAGEIRO, dados.destinatarioId, dados.conteudo, "")
        )
    }

    var perfilResposta: Response<PerfilPublico> =
        Response.success(PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), null, 0))

    override suspend fun perfilPublico(id: String): Response<PerfilPublico> {
        pedidos += "GET utilizadores/$id"
        return perfilResposta
    }

    override suspend fun avisos(id: String): Response<List<AvisoDaViagem>> {
        pedidos += "GET viagens/$id/avisos"
        return avisosResposta
    }

    override suspend fun aviso(id: String, dados: NovoAviso): Response<AvisoDaViagem> {
        pedidos += "POST viagens/$id/avisos"
        corpos += comoJson(dados)
        return Response.success(201, AvisoDaViagem("A1", dados.conteudo, ""))
    }

    override suspend fun notificacoes(pagina: Int, tamanho: Int): Response<PaginaNotificacoes> {
        pedidos += "GET notificacoes?pagina=$pagina&tamanhoPagina=$tamanho"
        return notificacoesResposta
    }

    /** Se não for null, `ler` espera por ele antes de responder (uma tarefa fica em curso). */
    var esperaAoLer: CompletableDeferred<Unit>? = null

    override suspend fun ler(id: String): Response<Unit> {
        pedidos += "PUT notificacoes/$id/ler"
        esperaAoLer?.await()
        return Response.success<Unit>(204, null)
    }

    override suspend fun lerTodas(): Response<Unit> {
        pedidos += "PUT notificacoes/ler-todas"
        return Response.success(Unit)
    }

    override suspend fun dispositivo(dados: TokenDispositivo): Response<Unit> {
        pedidos += "POST dispositivos"
        corpos += comoJson(dados)
        return Response.success<Unit>(204, null)
    }

    override suspend fun removerDispositivo(dados: TokenDispositivo): Response<Unit> {
        pedidos += "DELETE dispositivos"
        corpos += comoJson(dados)
        return Response.success<Unit>(204, null)
    }

    override suspend fun bilheteHub(): Response<BilheteHub> {
        pedidos += "POST autenticacao/bilhete-hub"
        return bilheteResposta
    }

    override suspend fun avaliar(dados: NovaAvaliacao): Response<AvaliacaoRegistada> {
        pedidos += "POST avaliacoes"
        corpos += comoJson(dados)
        return avaliarResposta
    }

    override suspend fun alterarAvaliacao(
        avaliadoId: String,
        dados: AlteracaoAvaliacao
    ): Response<AvaliacaoRegistada> {
        pedidos += "PUT avaliacoes/utilizadores/$avaliadoId"
        corpos += comoJson(dados)
        return Response.success(AvaliacaoRegistada(dados.classificacao, "2026-11-20T10:00:00Z"))
    }

    override suspend fun minhaAvaliacao(avaliadoId: String): Response<AvaliacaoRegistada> {
        pedidos += "GET avaliacoes/utilizadores/$avaliadoId/minha"
        return minhaAvaliacaoResposta
    }

    override suspend fun viagemEmComum(avaliadoId: String): Response<ViagemEmComum> {
        pedidos += "GET avaliacoes/utilizadores/$avaliadoId/viagem-comum"
        return viagemEmComumResposta
    }

    override suspend fun resumoAvaliacoes(utilizadorId: String): Response<ResumoAvaliacoes> {
        pedidos += "GET avaliacoes/utilizadores/$utilizadorId"
        return resumoResposta
    }
}
