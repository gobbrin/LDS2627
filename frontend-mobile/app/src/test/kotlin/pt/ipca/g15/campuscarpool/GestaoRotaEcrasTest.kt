package pt.ipca.g15.campuscarpool

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.ui.comunidade.resumoDaRota
import pt.ipca.g15.campuscarpool.ui.viagens.CriarViagemScreen
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoCriarViagem
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoGerirViagem
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemScreen

/** I079 no ecrã: rota guardada no mapa e «Ver nova rota» só na gestão da viagem. */
@RunWith(RobolectricTestRunner::class)
class GestaoRotaEcrasTest {
    @get:Rule val compose = createComposeRule()

    private val rota = daApi<RotaDaViagem>(
        "{\"pontosOrdenados\":[" +
            "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
            "\"latitude\":41.53,\"longitude\":-8.61}," +
            "{\"ordem\":1,\"tipo\":\"DestinoViagem\",\"local\":\"Braga\"," +
            "\"latitude\":41.55,\"longitude\":-8.42}]," +
            "\"geometria\":[[41.53,-8.61],[41.55,-8.42]],\"geometriaAproximada\":false," +
            "\"distanciaTotalKm\":30.0,\"duracaoTotalMinutos\":35," +
            "\"estimativaCusto\":{\"custoTotalEstimado\":7.0,\"custoPorParticipante\":3.5," +
            "\"moeda\":\"EUR\"}}"
    )
    private val aGerir =
        EstadoGerirViagem(viagem = detalhesViagemDeTeste, versao = 1)

    @Composable private fun Gerir(
        estado: EstadoGerirViagem,
        simular: (CamposViagem) -> Unit = {},
        locaisMudaram: () -> Unit = {}
    ) = MaterialTheme {
        GerirViagemScreen(estado, {}, {}, {}, {}, simular, locaisMudaram, {}, {})
    }

    private fun existe(texto: String) =
        compose.onNodeWithText(texto, substring = true).assertExists()

    @Test fun mostraARotaGuardadaNoMapa() {
        compose.setContent { Gerir(aGerir.copy(rota = rota)) }
        existe("Rota guardada")
        existe("Traçado rodoviário")
        compose.onNodeWithContentDescription("2. Braga (Destino)").assertExists()
    }

    @Test fun semRotaMostraOMotivoEOFormulario() {
        compose.setContent { Gerir(aGerir.copy(erroRota = "Serviço de mapas indisponível.")) }
        existe("Rota indisponível: Serviço de mapas indisponível.")
        compose.onNodeWithTag("viagem-guardar").assertExists()
    }

    @Test fun verNovaRotaEnviaOsLocaisEscritos() {
        var pedido: CamposViagem? = null
        var mudancas = 0
        compose.setContent {
            Gerir(aGerir, simular = { pedido = it }, locaisMudaram = { mudancas++ })
        }
        compose.onNodeWithTag("viagem-destino").performScrollTo().performTextClearance()
        compose.onNodeWithTag("viagem-destino").performTextInput("Porto")
        compose.onNodeWithTag("viagem-simular").performScrollTo().performClick()
        assertEquals("Porto", pedido!!.destino)
        assertEquals("Barcelos", pedido!!.origem)
        // Cada mudança do destino apaga a pré-visualização anterior.
        assertTrue(mudancas > 0)
    }

    @Test fun preVisualizacaoMostraKmMinutosECusto() {
        compose.setContent { Gerir(aGerir.copy(rotaSimulada = rota)) }
        existe("Nova rota (pré-visualização")
        existe("30,0 km · 35 min. Custo indicativo: 3,50 € por participante")
    }

    /** RC28-12: o subtítulo da pré-visualização é um cabeçalho para o TalkBack. */
    @Test fun rc2812SubtituloDaNovaRotaECabecalho() {
        compose.setContent { Gerir(aGerir.copy(rotaSimulada = rota)) }
        compose.onNodeWithText("Nova rota (pré-visualização", substring = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    /** RC22-11: numa viagem que já não é alterável, o erro da rota não convida a alterar. */
    @Test fun erroDaRotaNumaViagemNaoAlteravelNaoConvidaAAlterar() {
        val motivo = "A viagem já não está ativa: a rota não é recalculada."
        val indisponivel = detalhesViagemDeTeste.copy(estado = "Indisponibilizada")
        compose.setContent { Gerir(aGerir.copy(viagem = indisponivel, erroRota = motivo)) }
        existe("Rota indisponível: $motivo")
        compose.onNodeWithText("Podes alterar", substring = true).assertDoesNotExist()
    }

    @Test fun erroDaRotaNumaViagemAlteravelLembraQueSeAlteraNaMesma() {
        compose.setContent { Gerir(aGerir.copy(erroRota = "Serviço de mapas indisponível.")) }
        existe("Podes alterar a hora e os lugares na mesma.")
    }

    @Test fun aSimularDesativaOBotao() {
        compose.setContent { Gerir(aGerir.copy(aSimular = true)) }
        compose.onNodeWithTag("viagem-simular").assertIsNotEnabled()
        existe("A calcular a rota…")
    }

    @Test fun erroDaSimulacaoApareceJuntoDoBotao() {
        val mensagem = "A viagem já partiu ou já não está ativa: não pode ser alterada."
        compose.setContent { Gerir(aGerir.copy(erroSimulacao = mensagem)) }
        existe(mensagem)
    }

    @Test fun criarNaoTemVerNovaRota() {
        compose.setContent { MaterialTheme { CriarViagemScreen(EstadoCriarViagem(), {}, {}) } }
        compose.onNodeWithTag("viagem-simular").assertDoesNotExist()
    }

    @Test fun resumoSemCustoMostraSoKmEMinutos() {
        val semCusto = rota.copy(estimativaCusto = null)
        assertEquals("30,0 km · 35 min", resumoDaRota(semCusto))
    }
}
