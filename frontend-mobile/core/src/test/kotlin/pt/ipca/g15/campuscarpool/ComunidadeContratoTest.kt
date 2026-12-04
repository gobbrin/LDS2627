package pt.ipca.g15.campuscarpool

import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pt.ipca.g15.campuscarpool.data.remote.AlteracaoAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.ApiFactory
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.NovaAvaliacao
import pt.ipca.g15.campuscarpool.data.remote.PedidoNovo
import pt.ipca.g15.campuscarpool.data.remote.TokenDispositivo
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.domain.model.TokenAcesso

/**
 * Contrato da I112 nos pedidos S08 (`ComunidadeApi`), com um servidor HTTP local e as respostas
 * no formato da API v06: endereço, método, corpo enviado e leitura da resposta.
 */
class ComunidadeContratoTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var api: ComunidadeApi

    @Before fun preparar() {
        server.start(System.getProperty("testServerPort", "0").toInt())
        val base = server.url("/api/v1/")
        val sessao = SessaoManager(Memoria(), base.toString(), scope) { 0 }
        sessao.iniciar(TokenAcesso(token(), 3600))
        val cliente = ApiFactory.cliente(base, sessao)
        api = ApiFactory.criarServico(base, cliente, ComunidadeApi::class.java)
    }

    @After fun limpar() {
        scope.cancel()
        server.shutdown()
    }

    private fun resposta(codigo: Int, corpo: String = "") =
        server.enqueue(MockResponse().setResponseCode(codigo).setBody(corpo))

    private fun corpoToken() = TokenDispositivo("fcm-1")

    /** Corpo do último pedido recebido pelo servidor, como objeto JSON. */
    private fun corpoEnviado() =
        JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject

    @Test fun conversasPedemPaginaELeemOEnvelope() = runBlocking {
        resposta(
            200,
            "{\"total\":21,\"pagina\":2,\"tamanho\":20,\"conversas\":[{" +
                "\"outroUtilizadorId\":\"B\",\"outroUtilizadorNome\":\"Rui\"," +
                "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"Olá\"," +
                "\"ultimaMensagemEm\":\"2026-11-20T10:00:00Z\"}]}"
        )
        val envelope = api.conversas(2, 20).body()!!
        assertEquals(21, envelope.total)
        assertEquals("Rui", envelope.conversas!![0].outroUtilizadorNome)
        assertEquals("/api/v1/mensagens/conversas?pagina=2&tamanho=20", server.takeRequest().path)
    }

    /** Compatibilidade recuperada da V2: a API publicada pode ainda devolver só o array. */
    @Test fun conversasAceitamArrayLegadoDaApi() = runBlocking {
        resposta(
            200,
            "[{\"outroUtilizadorId\":\"B\",\"outroUtilizadorNome\":\"Rui\"," +
                "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"Olá\"," +
                "\"ultimaMensagemEm\":\"2026-11-20T10:00:00Z\"}]"
        )
        val envelope = api.conversas().body()!!
        assertEquals(1, envelope.total)
        assertEquals(1, envelope.pagina)
        assertEquals(1, envelope.tamanho)
        assertEquals("Rui", envelope.conversas!!.single().outroUtilizadorNome)
        assertEquals("/api/v1/mensagens/conversas?pagina=1&tamanho=20", server.takeRequest().path)
    }

    @Test fun bilheteDoHubUsaPostComOTokenDaSessao() = runBlocking {
        resposta(200, "{\"bilhete\":\"b-123\",\"expiraEm\":\"2026-11-20T10:00:30Z\"}")
        val bilhete = api.bilheteHub().body()!!
        assertEquals("b-123", bilhete.bilhete)
        val pedido = server.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/v1/autenticacao/bilhete-hub", pedido.path)
        assertEquals("Bearer ${token()}", pedido.getHeader("Authorization"))
    }

    @Test fun removerDispositivoUsaDeleteComSoOToken() = runBlocking {
        resposta(204)
        assertEquals(204, api.removerDispositivo(corpoToken()).code())
        val pedido = server.takeRequest()
        assertEquals("DELETE", pedido.method)
        assertEquals("/api/v1/dispositivos", pedido.path)
        val corpo = JsonParser.parseString(pedido.body.readUtf8()).asJsonObject
        assertEquals(setOf("token"), corpo.keySet())
        assertEquals("fcm-1", corpo.get("token").asString)
    }

    @Test fun registarDispositivoEnviaSoOToken() = runBlocking {
        resposta(204)
        api.dispositivo(corpoToken())
        val pedido = server.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals(
            setOf("token"),
            JsonParser.parseString(pedido.body.readUtf8()).asJsonObject.keySet()
        )
    }

    @Test fun notificacoesUsamTamanhoPagina() = runBlocking {
        resposta(200, "{\"itens\":[],\"naoLidas\":0,\"totalPaginas\":0}")
        api.notificacoes(3)
        assertEquals("/api/v1/notificacoes?pagina=3&tamanhoPagina=20", server.takeRequest().path)
    }

    @Test fun rotaDaViagemTrazPontosPlanosEGeometria() = runBlocking {
        resposta(200, ROTA_DA_API)
        val rota = api.rota("V1").body()!!
        assertEquals(41.53, rota.pontosOrdenados!![0].latitude!!, 0.0001)
        assertEquals(3, rota.geometria!!.size)
        assertEquals(-8.50, rota.geometria!![1][1], 0.0001)
        assertEquals("/api/v1/rotas/viagens/V1", server.takeRequest().path)
    }

    @Test fun rotaLegadaLeCoordenadasAninhadasEPermiteRetaAproximada() = runBlocking {
        resposta(
            200,
            "{\"pontosOrdenados\":[" +
                "{\"tipo\":\"Origem\",\"local\":\"Porto\",\"coordenadas\":{" +
                "\"latitude\":41.15,\"longitude\":-8.61}}," +
                "{\"tipo\":\"DestinoViagem\",\"local\":\"Felgueiras\"," +
                "\"coordenadas\":{\"latitude\":41.37,\"longitude\":-8.20}}]}"
        )
        val rota = api.rota("V1").body()!!
        assertEquals(listOf(0, 1), rota.pontosOrdenados!!.map { it.ordem })
        assertEquals(41.15, rota.pontosOrdenados[0].latitude!!, 0.001)
        assertEquals(-8.20, rota.pontosOrdenados[1].longitude!!, 0.001)
        assertTrue(rota.geometriaAproximada)
        assertEquals("/api/v1/rotas/viagens/V1", server.takeRequest().path)
    }

    @Test fun pedidoSemDestinoNaoEnviaOCampoANull() = runBlocking {
        resposta(201, "{\"id\":\"R1\",\"estado\":\"Pendente\"}")
        api.pedir(PedidoNovo("V1", "Rua A", null))
        // A API recusa campos a mais com 400; um ponto a null não pode ir no JSON (P-20).
        assertEquals(setOf("viagemId", "recolha"), corpoEnviado().keySet())
    }

    @Test fun mensagensAnterioresEnviamAntesDeETamanho() = runBlocking {
        resposta(200, "[]")
        api.mensagens("B", antesDe = "M1")
        assertEquals(
            "/api/v1/mensagens/conversa/B?antesDe=M1&tamanho=50",
            server.takeRequest().path
        )
    }

    @Test fun historicoPedePaginaETamanho() = runBlocking {
        resposta(
            200,
            "{\"pagina\":2,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":0," +
                "\"viagensComoPassageiro\":0,\"pedidosEfetuados\":21,\"pedidosRecebidos\":0," +
                "\"notificacoes\":0,\"avisos\":0},\"pedidosEfetuados\":[]}"
        )
        val pagina = api.historico(2).body()!!
        assertEquals(21, pagina.totais.pedidosEfetuados)
        assertEquals("/api/v1/historico?pagina=2&tamanho=20", server.takeRequest().path)
    }

    @Test fun historicoLegadoSemTotaisNaoDeixaParticipacoesComTotaisNulos() = runBlocking {
        resposta(
            200,
            "{\"pedidosEfetuados\":[{\"id\":\"P1\",\"origem\":\"Porto\"," +
                "\"destino\":\"Felgueiras\",\"estado\":\"Pendente\"}]," +
                "\"viagensComoCondutor\":[],\"viagensComoPassageiro\":[]," +
                "\"pedidosRecebidos\":[],\"notificacoes\":[],\"avisos\":[]}"
        )
        val pagina = api.historico(1).body()!!
        assertEquals(1, pagina.totais.pedidosEfetuados)
        assertEquals(1, pagina.pedidosEfetuados!!.size)
        assertEquals("Pendente", pagina.pedidosEfetuados.single().estado)
        assertNull(pagina.pedidosEfetuados.single().viagemId)
        assertEquals("/api/v1/historico?pagina=1&tamanho=20", server.takeRequest().path)
    }

    @Test fun avaliacaoEnviaViagemAvaliadoEClassificacao() = runBlocking {
        resposta(201, "{\"classificacao\":4,\"data\":\"2026-11-20T10:00:00Z\"}")
        val registada = api.avaliar(NovaAvaliacao("V1", "U2", 4)).body()!!
        assertEquals(4, registada.classificacao)
        assertEquals(setOf("viagemId", "avaliadoId", "classificacao"), corpoEnviado().keySet())
    }

    /** RC27-17: alterar usa `PUT` no caminho do avaliado, com só a classificação no corpo. */
    @Test fun alterarAvaliacaoUsaPutComSoAClassificacao() = runBlocking {
        resposta(200, "{\"classificacao\":5,\"data\":\"2026-11-20T10:00:00Z\"}")
        val alterada = api.alterarAvaliacao("U2", AlteracaoAvaliacao(5)).body()!!
        assertEquals(5, alterada.classificacao)
        val pedido = server.takeRequest()
        assertEquals("PUT", pedido.method)
        assertEquals("/api/v1/avaliacoes/utilizadores/U2", pedido.path)
        assertEquals(
            "{\"classificacao\":5}",
            JsonParser.parseString(pedido.body.readUtf8()).asJsonObject.toString()
        )
    }

    @Test fun minhaAvaliacaoUsaOCaminhoDoAvaliado() = runBlocking {
        resposta(404, "{\"erro\":\"Avaliação não encontrada.\"}")
        assertEquals(404, api.minhaAvaliacao("U2").code())
        assertEquals("/api/v1/avaliacoes/utilizadores/U2/minha", server.takeRequest().path)
    }

    /** RC27-D1: caminho e corpo de `/viagem-comum` e do resumo das avaliações. */
    @Test fun viagemEmComumEResumoUsamOCaminhoDoAvaliado() = runBlocking {
        resposta(200, "{\"viagemId\":\"V9\"}")
        assertEquals("V9", api.viagemEmComum("U2").body()!!.viagemId)
        assertEquals("/api/v1/avaliacoes/utilizadores/U2/viagem-comum", server.takeRequest().path)

        resposta(200, "{\"classificacaoMedia\":4.3,\"totalAvaliacoes\":3}")
        val resumo = api.resumoAvaliacoes("U2").body()!!
        assertEquals(4.3, resumo.classificacaoMedia!!, 0.0)
        assertEquals(3, resumo.totalAvaliacoes)
        assertEquals("/api/v1/avaliacoes/utilizadores/U2", server.takeRequest().path)
    }

    /** RC27-01: as viagens como passageiro trazem o estado da participação (RF-F009-03). */
    @Test fun historicoLeOEstadoDaParticipacao() = runBlocking {
        resposta(
            200,
            "{\"pagina\":1,\"tamanho\":20,\"viagensComoPassageiro\":[{\"id\":\"V1\"," +
                "\"origem\":\"A\",\"destino\":\"B\",\"partidaEm\":\"2026-12-01T09:30:00Z\"," +
                "\"estado\":\"Ativa\",\"lugaresOferecidos\":null,\"participacaoId\":\"P1\"," +
                "\"estadoParticipacao\":\"Cancelada\"}]}"
        )
        val viagem = api.historico(1).body()!!.viagensComoPassageiro!!.single()
        assertEquals("P1", viagem.participacaoId)
        assertEquals("Cancelada", viagem.estadoParticipacao)
    }

    companion object {
        /** Corpo de `GET /rotas/viagens/{id}` com os campos da I112 (pontos planos, geometria). */
        const val ROTA_DA_API =
            "{\"viagemId\":\"V1\",\"participacoesAceites\":0,\"pontosOrdenados\":[" +
                "{\"ordem\":1,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
                "\"latitude\":41.53,\"longitude\":-8.61}," +
                "{\"ordem\":2,\"tipo\":\"Destino\",\"local\":\"Braga\"," +
                "\"latitude\":41.55,\"longitude\":-8.42}]," +
                "\"segmentos\":[{\"deOrdem\":1,\"ateOrdem\":2,\"distanciaKm\":21.5," +
                "\"duracaoMinutos\":25}],\"distanciaTotalKm\":21.5,\"duracaoTotalMinutos\":25," +
                "\"geometria\":[[41.53,-8.61],[41.54,-8.50],[41.55,-8.42]]," +
                "\"geometriaAproximada\":false}"
    }
}
