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
import org.junit.Before
import org.junit.Test
import pt.ipca.g15.campuscarpool.data.repository.ViagemRepository
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.domain.model.TokenAcesso

/**
 * I079: pedidos do ecrã de gestão contra um servidor HTTP local, no formato da API v06
 * (`SimularAlteracaoViagem { origem?, destino? }` → `RotaDaViagem`, `ViagensController.cs`).
 */
class SimularAlteracaoContratoTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var viagens: ViagemRepository
    private val id = "3fa85f64-5717-4562-b3fc-2c963f66afa6"

    // Rota da API com o custo indicativo (RF-F008-10), como devolve `simular-alteracao`.
    private val rotaComCusto = ComunidadeContratoTest.ROTA_DA_API.dropLast(1) +
        ",\"estimativaCusto\":{\"distanciaKm\":21.5,\"precoPorKm\":0.2," +
        "\"passageirosAceites\":1,\"totalParticipantes\":2,\"custoTotalEstimado\":4.3," +
        "\"custoPorParticipante\":2.15,\"indicativo\":true,\"moeda\":\"EUR\"}}"

    @Before fun preparar() {
        server.start(System.getProperty("testServerPort", "0").toInt())
        val base = server.url("/api/v1/")
        val sessao = SessaoManager(Memoria(), base.toString(), scope) { 0 }
        sessao.iniciar(TokenAcesso(token(), 3600))
        viagens = ViagemRepository(apiDeTeste(base, sessao))
    }

    @After fun limpar() {
        scope.cancel()
        server.shutdown()
    }

    private fun resposta(codigo: Int, corpo: String) =
        server.enqueue(MockResponse().setResponseCode(codigo).setBody(corpo))

    @Test fun simularEnviaSoOrigemEDestinoELeOCusto() = runBlocking {
        resposta(200, rotaComCusto)
        val r = viagens.simularAlteracao(id, "Barcelos", "Braga, Gualtar") as Resultado.Sucesso
        assertEquals(2.15, r.valor.estimativaCusto!!.custoPorParticipante, 0.001)
        assertEquals("EUR", r.valor.estimativaCusto!!.moeda)
        assertEquals(3, r.valor.geometria!!.size)
        val pedido = server.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/v1/viagens/$id/simular-alteracao", pedido.path)
        val corpo = JsonParser.parseString(pedido.body.readUtf8()).asJsonObject
        assertEquals(setOf("origem", "destino"), corpo.keySet())
        assertEquals("Barcelos", corpo.get("origem").asString)
        assertEquals("Braga, Gualtar", corpo.get("destino").asString)
    }

    @Test fun rotaGuardadaUsaGetSemCorpo() = runBlocking {
        resposta(200, ComunidadeContratoTest.ROTA_DA_API)
        val r = viagens.rota(id) as Resultado.Sucesso
        assertEquals(2, r.valor.pontosOrdenados!!.size)
        val pedido = server.takeRequest()
        assertEquals("GET", pedido.method)
        assertEquals("/api/v1/rotas/viagens/$id", pedido.path)
        assertEquals(0L, pedido.bodySize)
    }

    @Test fun viagemNaoEditavelDevolve409ComAMensagem() = runBlocking {
        resposta(
            409,
            "{\"erro\":\"A viagem já partiu ou já não está ativa: não pode ser alterada.\"}"
        )
        val r = viagens.simularAlteracao(id, "Barcelos", "Porto") as Resultado.Falha
        assertEquals(409, r.status)
        assertEquals("A viagem já partiu ou já não está ativa: não pode ser alterada.", r.mensagem)
    }

    @Test fun falhaDosMapasDevolve502ComAMensagem() = runBlocking {
        resposta(502, "{\"erro\":\"Serviço de mapas indisponível.\"}")
        val r = viagens.simularAlteracao(id, "Barcelos", "Porto") as Resultado.Falha
        assertEquals(502, r.status)
        assertEquals("Serviço de mapas indisponível.", r.mensagem)
    }
}
