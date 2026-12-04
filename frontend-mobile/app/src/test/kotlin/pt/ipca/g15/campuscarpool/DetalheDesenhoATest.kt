package pt.ipca.g15.campuscarpool

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.ParticipacaoPropria
import pt.ipca.g15.campuscarpool.ui.LinhaComDoisNos
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemVm
import pt.ipca.g15.campuscarpool.ui.comunidade.EventosPedido
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDaFaixa
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDasMedidas
import retrofit2.Response

/** O erro da rota com o mesmo começo do web, para se saber o que falhou. */
private const val ERRO_DA_ROTA = "A rota está indisponível: Serviço de mapas indisponível."

/**
 * Desenho A, passo A1 (`9-m4/61-desenho-a.md`, decisões 4, 7, 10 e d): o detalhe da viagem na
 * app com a faixa do pedido no topo, uma só distância e duração, «Contactar condutor» como ação
 * principal e, sem serviço de mapas, a origem e o destino em linha por cima do erro.
 */
@RunWith(RobolectricTestRunner::class)
class DetalheDesenhoATest {
    @get:Rule val compose = createComposeRule()
    private val api = ComunidadeApiFalsa()

    /** Viagem com a distância e a duração guardadas na criação (54,0 km, 48 min). */
    private val comMedidas = detalheComunidade.copy(distanciaKm = 54.0, duracaoMinutos = 48)

    /** Rota com as recolhas (60,5 km, 58 min) e os dois extremos, como `GET /rotas/viagens/{id}`. */
    private val rotaComMedidas: RotaDaViagem = daApi(
        "{\"pontosOrdenados\":[" +
            "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
            "\"latitude\":41.53,\"longitude\":-8.61}," +
            "{\"ordem\":1,\"tipo\":\"DestinoViagem\",\"local\":\"Braga\"," +
            "\"latitude\":41.55,\"longitude\":-8.42}]," +
            "\"geometria\":[[41.53,-8.61],[41.55,-8.42]],\"geometriaAproximada\":false," +
            "\"distanciaTotalKm\":60.5,\"duracaoTotalMinutos\":58}"
    )

    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { conteudo() } }
        compose.waitForIdle()
    }

    /**
     * Detalhe de `viagem` visto por `utilizador`, já com a rota que a API falsa devolver.
     * Devolve o ViewModel, para os testes que leem o estado que o ecrã não mostra.
     */
    private fun detalhe(
        viagem: DetalhesViagem = comMedidas,
        utilizador: String = PASSAGEIRO
    ): DetalheViagemVm {
        api.detalheResposta = Response.success(viagem)
        val vm = DetalheViagemVm(api) { utilizador }
        mostrar { DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm) }
        return vm
    }

    /** Quantas vezes a rota da viagem foi pedida à API falsa. */
    private fun pedidosDaRota(): Int = api.pedidos.count { it == "GET rotas/viagens/$ID_VIAGEM" }

    /** Topo do nó com o texto `texto` (mesmo fora do ecrã, dentro da coluna que desliza). */
    private fun topo(texto: String): Dp =
        compose.onNodeWithText(texto, substring = true).getUnclippedBoundsInRoot().top

    // ---------- Faixa do pedido (decisão 4) ----------

    @Test fun textoDaFaixaSoParaQuemTemPedidoPendenteOuAceite() {
        val pendente = detalheComunidade.copy(
            minhaParticipacao = ParticipacaoPropria("R5", "Pendente")
        )
        val aceite = detalheComunidade.copy(minhaParticipacao = ParticipacaoPropria("R5", "Aceite"))
        assertEquals("O teu pedido nesta viagem está pendente.", textoDaFaixa(pendente, false))
        assertEquals("O teu pedido nesta viagem está aceite.", textoDaFaixa(aceite, false))
        // Rejeitado: a API devolve minhaParticipacao a null e o detalhe fica como está (4).
        assertNull(textoDaFaixa(detalheComunidade, false))
        // O condutor não tem pedido na própria viagem.
        assertNull(textoDaFaixa(aceite, true))
    }

    @Test fun faixaDoPedidoPendenteFicaEntreOCabecalhoEARota() {
        api.rotaResposta = Response.success(rotaComMedidas)
        detalhe(comMedidas.copy(minhaParticipacao = ParticipacaoPropria("R5", "Pendente")))
        val faixa = topo("O teu pedido nesta viagem está pendente.")
        assertTrue(topo("Condutor: Carla") < faixa)
        assertTrue(faixa < topo("Traçado rodoviário"))
        assertTrue(faixa < topo("Contactar condutor"))
    }

    @Test fun faixaDoPedidoAceiteAparece() {
        detalhe(comMedidas.copy(minhaParticipacao = ParticipacaoPropria("R5", "Aceite")))
        compose.onNodeWithText("O teu pedido nesta viagem está aceite.").assertExists()
    }

    @Test fun semPedidoNaoHaFaixa() {
        detalhe()
        compose.onNodeWithText("O teu pedido nesta viagem", substring = true).assertDoesNotExist()
    }

    // ---------- Ação principal (decisão 10) ----------

    @Test fun contactarCondutorVemAntesDasOutrasAcoes() {
        detalhe(comMedidas.copy(minhaParticipacao = ParticipacaoPropria("R5", "Aceite")))
        val contactar = topo("Contactar condutor")
        assertTrue(contactar < topo("Pedir ou gerir participação"))
        assertTrue(contactar < topo("Avisos da viagem"))
    }

    // ---------- Uma só distância e duração (decisão 7) ----------

    @Test fun medidasDaRotaQuandoExisteSenaoDaViagem() {
        assertEquals("60,5 km · 58 min", textoDasMedidas(comMedidas, rotaComMedidas, false))
        assertEquals("54,0 km · 48 min", textoDasMedidas(comMedidas, null, false))
        // Enquanto a rota carrega, nenhum valor que ia mudar a seguir (como o «…» do web).
        assertEquals("… km · … min", textoDasMedidas(comMedidas, null, true))
        // Sem nenhuma das duas, o texto do web.
        assertEquals(
            "Distância e duração indisponíveis.",
            textoDasMedidas(detalheComunidade, null, false)
        )
    }

    @Test fun detalheMostraSoADistanciaDaRota() {
        api.rotaResposta = Response.success(rotaComMedidas)
        detalhe()
        compose.onNodeWithText("60,5 km · 58 min").assertExists()
        compose.onNodeWithText("54,0 km", substring = true).assertDoesNotExist()
    }

    @Test fun detalheMostraADistanciaDaViagemQuandoARotaFalha() {
        api.rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        detalhe()
        compose.onNodeWithText("54,0 km · 48 min").assertExists()
    }

    @Test fun enquantoARotaCarregaADistanciaFicaPorSaber() {
        val espera = CompletableDeferred<Unit>()
        api.esperaNaRota = espera
        api.rotaResposta = Response.success(rotaComMedidas)
        detalhe()
        compose.onNodeWithText("… km · … min").assertExists()
        compose.onNodeWithText("54,0 km", substring = true).assertDoesNotExist()
        espera.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText("60,5 km · 58 min").assertExists()
    }

    // ---------- Sem serviço de mapas (decisão d) ----------

    @Test fun semMapasMostraOrigemEDestinoEmLinhaPorCimaDoErro() {
        api.rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        detalhe()
        val linha = compose.onNodeWithContentDescription("Origem: Barcelos, destino: Braga")
            .getUnclippedBoundsInRoot().top
        assertTrue(linha < topo(ERRO_DA_ROTA))
        // O erro da rota aparece uma vez, junto da linha, e não também no topo do ecrã.
        compose.onAllNodesWithText(ERRO_DA_ROTA).assertCountEquals(1)
    }

    @Test fun eventoDoHubDepoisDaFalhaMostraARotaETiraOErro() {
        api.rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        val vm = detalhe()
        assertEquals("Serviço de mapas indisponível.", vm.erroRota)
        api.rotaResposta = Response.success(rotaComMedidas)
        EventosPedido.alteracoes.tryEmit(Unit)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("2. Braga (Destino)").assertExists()
        compose.onNodeWithText(ERRO_DA_ROTA).assertDoesNotExist()
        // O ecrã esconde o erro sempre que há rota; o ViewModel tem de o apagar de facto, para
        // não voltar a aparecer quando a rota faltar outra vez.
        assertEquals("", vm.erroRota)
    }

    @Test fun eventoDoHubComARotaAFalharMantemARotaQueSeVia() {
        api.rotaResposta = Response.success(rotaComMedidas)
        val vm = detalhe()
        assertEquals(1, pedidosDaRota())
        api.rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        EventosPedido.alteracoes.tryEmit(Unit)
        compose.waitForIdle()
        // A rota voltou a ser pedida (falhou) e a que se via ficou, sem erro.
        assertEquals(2, pedidosDaRota())
        compose.onNodeWithContentDescription("2. Braga (Destino)").assertExists()
        compose.onNodeWithText("60,5 km · 58 min").assertExists()
        compose.onNodeWithText(ERRO_DA_ROTA).assertDoesNotExist()
        assertEquals("", vm.erroRota)
    }

    // ---------- Linha com dois nós (Componentes.kt, reutilizada na A3) ----------

    @Test fun linhaComDoisNosMostraOrigemEmCimaEDestinoEmBaixo() {
        mostrar { LinhaComDoisNos("Porto", "Braga") }
        compose.onNodeWithContentDescription("Origem: Porto, destino: Braga").assertExists()
        // A linha junta os textos num só nó para o TalkBack; a posição de cada um vê-se na
        // árvore sem junção.
        val porto = compose.onNodeWithText("Porto", useUnmergedTree = true)
        val braga = compose.onNodeWithText("Braga", useUnmergedTree = true)
        assertTrue(
            porto.getUnclippedBoundsInRoot().top < braga.getUnclippedBoundsInRoot().top
        )
    }
}
