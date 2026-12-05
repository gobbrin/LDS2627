package pt.ipca.g15.campuscarpool

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.ViagemEncontrada
import pt.ipca.g15.campuscarpool.ui.comunidade.HORA_DE_PORTUGAL
import pt.ipca.g15.campuscarpool.ui.comunidade.MeusPedidosScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.MeusPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.horaPt
import pt.ipca.g15.campuscarpool.ui.comunidade.pedidoFechado
import pt.ipca.g15.campuscarpool.ui.comunidade.viagensPorDia
import retrofit2.Response

/**
 * Desenho A, passo A3 (`9-m4/61-desenho-a.md`, decisões 8, a e c): a pesquisa agrupada por dia,
 * com o cabeçalho por extenso, só a hora em cada viagem, a linha com dois nós e a nota «Hora de
 * Portugal continental» junto ao total; «Os meus pedidos» com a hora e a linha, o estado num
 * distintivo e os pedidos rejeitados ou cancelados a cinzento.
 */
@RunWith(RobolectricTestRunner::class)
class ListasDesenhoATest {
    @get:Rule val compose = createComposeRule()
    private val api = ComunidadeApiFalsa()

    /** JSON de uma viagem da pesquisa, com o condutor Carla e 2 pontos adicionais. */
    private fun viagemJson(id: String, origem: String, destino: String, partidaEm: String) =
        "{\"id\":\"$id\",\"origem\":\"$origem\",\"destino\":\"$destino\"," +
            "\"partidaEm\":\"$partidaEm\",\"lugaresDisponiveis\":2,\"distanciaKm\":21.5," +
            "\"duracaoMinutos\":25,\"pontosAdicionais\":2," +
            "\"condutor\":{\"id\":\"C\",\"nome\":\"Carla\",\"classificacaoMedia\":4.5}}"

    /**
     * Três viagens por ordem de partida (como a API): duas na segunda-feira 30/11 (07:40 e 18:10
     * em Portugal, inverno = UTC) e uma na terça-feira 01/12 às 08:15.
     */
    private val tresViagens = "[" +
        viagemJson("V1", "Barcelos", "Braga", "2026-11-30T07:40:00Z") + "," +
        viagemJson("V2", "Porto", "Felgueiras", "2026-11-30T18:10:00Z") + "," +
        viagemJson("V3", "Amarante", "Guimarães", "2026-12-01T08:15:00Z") + "]"

    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { conteudo() }
            }
        }
        compose.waitForIdle()
    }

    private fun clicar(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Topo do nó com o texto `texto` (mesmo fora do ecrã, dentro da coluna que desliza). */
    private fun topo(texto: String): Dp =
        compose.onNodeWithText(texto).getUnclippedBoundsInRoot().top

    /** Topo da linha com dois nós de `origem` para `destino` (pelo nome que o TalkBack lê). */
    private fun topoDaLinha(origem: String, destino: String): Dp =
        compose.onNodeWithContentDescription("Origem: $origem, destino: $destino")
            .getUnclippedBoundsInRoot().top

    /** Mostra a pesquisa e pesquisa com a resposta `viagens` (array JSON) e `total`. */
    private fun pesquisar(viagens: String, total: Int) {
        api.pesquisaResposta = Response.success(
            daApi("{\"total\":$total,\"pagina\":1,\"tamanho\":20,\"viagens\":$viagens}")
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        clicar("Pesquisar")
    }

    // ---------- Funções puras ----------

    @Test fun viagensPorDiaAgrupaPeloDiaDePortugalPelaOrdemDaApi() {
        val viagens = listaDaApi<ViagemEncontrada>(tresViagens)
        val dias = viagensPorDia(viagens)
        assertEquals(
            listOf("Segunda-feira, 30 de novembro", "Terça-feira, 1 de dezembro"),
            dias.map { it.titulo }
        )
        assertEquals(listOf("V1", "V2"), dias[0].viagens.map { it.id })
        assertEquals(listOf("V3"), dias[1].viagens.map { it.id })
    }

    @Test fun viagensPorDiaUsaODiaDePortugalENaoODeUtc() {
        // 23:30 UTC de 1 de julho é 00:30 de 2 de julho em Portugal (verão, UTC+1).
        val viagens = listaDaApi<ViagemEncontrada>(
            "[" + viagemJson("V1", "A", "B", "2026-07-01T22:00:00Z") + "," +
                viagemJson("V2", "A", "B", "2026-07-01T23:30:00Z") + "]"
        )
        val dias = viagensPorDia(viagens)
        assertEquals(
            listOf("Quarta-feira, 1 de julho", "Quinta-feira, 2 de julho"),
            dias.map { it.titulo }
        )
    }

    @Test fun horaPtDaSoAHoraDePortugal() {
        assertEquals("09:30", horaPt("2026-07-01T08:30:00Z"))
        assertEquals("07:40", horaPt("2026-11-30T07:40:00Z"))
        assertEquals("ontem", horaPt("ontem"))
    }

    @Test fun pedidoFechadoSoParaRejeitadoECancelado() {
        assertTrue(pedidoFechado("Rejeitada"))
        assertTrue(pedidoFechado("Cancelada"))
        assertFalse(pedidoFechado("Pendente"))
        assertFalse(pedidoFechado("Aceite"))
    }

    // ---------- Pesquisa ----------

    @Test fun pesquisaMostraUmCabecalhoPorDiaAntesDasViagensDesseDia() {
        pesquisar(tresViagens, 3)
        val segunda = topo("Segunda-feira, 30 de novembro")
        val terca = topo("Terça-feira, 1 de dezembro")
        assertTrue(segunda < topoDaLinha("Barcelos", "Braga"))
        assertTrue(topoDaLinha("Porto", "Felgueiras") < terca)
        assertTrue(terca < topoDaLinha("Amarante", "Guimarães"))
        // Os cabeçalhos dos dias são cabeçalhos para o TalkBack.
        val cabecalho = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        compose.onNodeWithText("Segunda-feira, 30 de novembro").assert(cabecalho)
        compose.onNodeWithText("Terça-feira, 1 de dezembro").assert(cabecalho)
    }

    @Test fun pesquisaMostraSoAHoraEALinhaComDoisNos() {
        pesquisar(tresViagens, 3)
        compose.onNodeWithText("07:40").assertExists()
        compose.onNodeWithText("18:10").assertExists()
        compose.onNodeWithText("08:15").assertExists()
        // A data completa já não está na linha (está no cabeçalho do dia).
        compose.onNodeWithText("30/11/2026", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Origem: Barcelos, destino: Braga").assertExists()
    }

    @Test fun pesquisaMantemPontosAdicionaisPerfilECusto() {
        var aberta = ""
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[" +
                    viagemJson("V1", "Barcelos", "Braga", "2026-11-30T07:40:00Z") + "]}"
            )
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({ aberta = it }, {}, vm) }
        clicar("Pesquisar")
        compose.onNodeWithText("2 pontos adicionais").assertExists()
        compose.onNodeWithText("21,5 km · 25 min").assertExists()
        compose.onNodeWithText("Condutor: Carla · Classificação 4,5").assertExists()
        compose.onNodeWithText("2 lugares disponíveis").assertExists()
        compose.onNodeWithText("Perfil de Carla").assertExists()
        clicar("Consultar detalhe")
        assertEquals("V1", aberta)
    }

    /** Decisão c: a nota da hora fica logo a seguir ao total, e só quando há resultados. */
    @Test fun notaDaHoraJuntoAoTotal() {
        pesquisar(tresViagens, 3)
        val total = topo("3 viagens encontradas")
        val nota = topo(HORA_DE_PORTUGAL)
        assertTrue(total < nota)
        assertTrue(nota < topo("Segunda-feira, 30 de novembro"))
    }

    @Test fun semResultadosNaoHaNotaDaHora() {
        pesquisar("[]", 0)
        compose.onNodeWithText("0 viagens encontradas").assertExists()
        compose.onNodeWithText(HORA_DE_PORTUGAL).assertDoesNotExist()
    }

    // ---------- Os meus pedidos ----------

    private fun meusPedidos(vararg pedidos: String) {
        api.historicoResposta = Response.success(
            historicoComPedidos(pedidos.joinToString(","), total = pedidos.size)
        )
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        mostrar { MeusPedidosScreen({}, vm) }
    }

    private fun pedidoJson(id: String, origem: String, destino: String, estado: String) =
        "{\"id\":\"$id\",\"viagemId\":\"V$id\",\"origem\":\"$origem\",\"destino\":\"$destino\"," +
            "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"estado\":\"$estado\"," +
            "\"pontoRecolha\":null,\"pontoDestino\":null}"

    @Test fun meusPedidosComAHoraALinhaEOEstado() {
        meusPedidos(
            pedidoJson("R1", "Barcelos", "Braga", "Pendente"),
            pedidoJson("R2", "Porto", "Felgueiras", "Rejeitada"),
            pedidoJson("R3", "Amarante", "Guimarães", "Cancelada")
        )
        compose.onNodeWithContentDescription("Origem: Barcelos, destino: Braga").assertExists()
        compose.onNodeWithContentDescription("Origem: Porto, destino: Felgueiras").assertExists()
        compose.onNodeWithText("Pendente").assertExists()
        compose.onNodeWithText("Rejeitada").assertExists()
        compose.onNodeWithText("Cancelada").assertExists()
        // Os textos do produto mantêm-se: data da partida, pontos e ações.
        compose.onAllNodesWithText("Pontos: origem da viagem → destino da viagem", substring = true)
            .assertCountEquals(3)
        assertTrue(topoDaLinha("Barcelos", "Braga") < topoDaLinha("Porto", "Felgueiras"))
    }

    @Test fun pedidoRejeitadoMantemOEstadoEscritoEOAbrirViagem() {
        meusPedidos(pedidoJson("R2", "Porto", "Felgueiras", "Rejeitada"))
        // A cor cinzenta não se lê nos testes; o estado continua escrito e a viagem abre-se.
        compose.onNodeWithText("Rejeitada").assertExists()
        compose.onNodeWithText("Partida: 01/12/2099 às 09:30").assertExists()
        compose.onNodeWithText("Abrir viagem").assertExists()
        compose.onNodeWithText("Cancelar").assertDoesNotExist()
    }
}
