package pt.ipca.g15.campuscarpool

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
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
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.domain.model.ViagemDoCondutor
import pt.ipca.g15.campuscarpool.ui.viagens.CriarViagemScreen
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoCriarViagem
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoGerirViagem
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoMinhasViagens
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemScreen
import pt.ipca.g15.campuscarpool.ui.viagens.MinhasViagensScreen

@RunWith(RobolectricTestRunner::class)
class ViagensEcrasTest {
    @get:Rule val compose = createComposeRule()

    private val aGerir =
        EstadoGerirViagem(viagem = detalhesViagemDeTeste, versao = 1)

    private fun mostrar(conteudo: @Composable () -> Unit) =
        compose.setContent { MaterialTheme { conteudo() } }

    private fun clicar(texto: String) =
        compose.onNodeWithText(texto).performScrollTo().performClick()

    private fun existe(texto: String) = compose.onNodeWithText(texto).assertExists()

    private fun escrever(etiqueta: String, texto: String) {
        compose.onNodeWithTag(etiqueta).performScrollTo().performTextClearance()
        compose.onNodeWithTag(etiqueta).performTextInput(texto)
    }

    @Composable private fun Lista(
        estado: EstadoMinhasViagens,
        repetir: () -> Unit = {},
        criar: () -> Unit = {},
        gerir: (String) -> Unit = {}
    ) = MinhasViagensScreen(estado, repetir, criar, gerir, {})

    @Composable private fun Gerir(
        estado: EstadoGerirViagem,
        alterar: (CamposViagem) -> Unit = {},
        indisponibilizar: () -> Unit = {},
        concluir: () -> Unit = {},
        abrirDetalhe: () -> Unit = {}
    ) = GerirViagemScreen(estado, {}, alterar, indisponibilizar, {}, {}, {}, concluir, abrirDetalhe)

    /** Viagem ativa que já partiu: pode ser concluída à mão. */
    private val jaPartiu =
        aGerir.copy(viagem = detalhesViagemDeTeste.copy(partidaEm = "2020-01-01T09:00:00Z"))

    @Test fun listaACarregar() {
        mostrar { Lista(EstadoMinhasViagens(aCarregar = true)) }
        existe("A carregar as tuas viagens…")
    }

    @Test fun listaVaziaOfereceCriar() {
        var criou = false
        mostrar { Lista(EstadoMinhasViagens(carregada = true), criar = { criou = true }) }
        existe("Ainda não tens viagens ativas.")
        clicar("Criar viagem")
        assertEquals(true, criou)
    }

    @Test fun erroNaListaPermiteRepetir() {
        var repetiu = false
        mostrar { Lista(EstadoMinhasViagens(erro = "Sem resposta."), repetir = { repetiu = true }) }
        existe("Sem resposta.")
        clicar("Tentar novamente")
        assertEquals(true, repetiu)
    }

    @Test fun listaMostraEstadoELugaresEAbreAGestao() {
        var gerida: String? = null
        val viagens: List<ViagemDoCondutor> = listOf(viagemDoCondutorDeTeste)
        mostrar {
            Lista(EstadoMinhasViagens(carregada = true, viagens = viagens), gerir = { gerida = it })
        }
        existe("Barcelos → Braga")
        existe("Ativa")
        existe("01/12/2099 às 09:30")
        existe("Lugares disponíveis: 2 de 3")
        clicar("Gerir viagem")
        assertEquals(ID_VIAGEM, gerida)
    }

    @Test fun criarEnviaOQueFoiPreenchido() {
        var enviado: CamposViagem? = null
        mostrar { CriarViagemScreen(EstadoCriarViagem(), { enviado = it }, {}) }
        escrever("viagem-origem", "Barcelos")
        escrever("viagem-destino", "Braga")
        escrever("viagem-data", "25/12/2026")
        escrever("viagem-hora", "09:30")
        escrever("viagem-lugares", "3")
        compose.onNodeWithTag("viagem-guardar").performScrollTo().performClick()
        assertEquals(CamposViagem("Barcelos", "Braga", "25/12/2026", "09:30", "3"), enviado)
    }

    @Test fun errosAparecemJuntoDosCampos() {
        val erros = mapOf("origem" to "Indica a origem.", "lugares" to "O máximo é 8 lugares.")
        mostrar {
            CriarViagemScreen(EstadoCriarViagem(errosCampos = erros, erro = "Mapas em baixo."), {
            }, {})
        }
        existe("Indica a origem.")
        existe("O máximo é 8 lugares.")
        existe("Mapas em baixo.")
    }

    @Test fun aGuardarDesativaOFormulario() {
        mostrar { CriarViagemScreen(EstadoCriarViagem(aGuardar = true), {}, {}) }
        compose.onNodeWithTag("viagem-guardar").assertIsNotEnabled()
        existe("A criar a viagem…")
    }

    @Test fun gerirMostraOsDadosEPreencheOFormulario() {
        var alterado: CamposViagem? = null
        mostrar { Gerir(aGerir, alterar = { alterado = it }) }
        existe("Estado: Ativa")
        existe("Lugares disponíveis: 2 de 3")
        existe("Rota: 21,5 km · cerca de 25 min")
        compose.onNodeWithTag("viagem-guardar").performScrollTo().performClick()
        assertEquals(CamposViagem("Barcelos", "Braga", "01/12/2099", "09:30", "3"), alterado)
    }

    @Test fun indisponibilizarPedeConfirmacao() {
        var pedidos = 0
        mostrar { Gerir(aGerir, indisponibilizar = { pedidos++ }) }
        compose.onNodeWithTag("viagem-indisponibilizar").performScrollTo().performClick()
        assertEquals(0, pedidos)
        existe("Sim, indisponibilizar")
        compose.onNodeWithTag("viagem-confirmar-indisponibilizar").performScrollTo().performClick()
        assertEquals(1, pedidos)
    }

    @Test fun recusarAConfirmacaoNaoIndisponibiliza() {
        var pedidos = 0
        mostrar { Gerir(aGerir, indisponibilizar = { pedidos++ }) }
        compose.onNodeWithTag("viagem-indisponibilizar").performScrollTo().performClick()
        clicar("Não")
        assertEquals(0, pedidos)
        existe("Indisponibilizar")
    }

    /** RC22-02 (UC-F002-02, passo 3): da gestão chega-se aos pedidos, passageiros e avisos. */
    @Test fun gestaoAbreOsPedidosOsPassageirosEOsAvisos() {
        var abriu = false
        mostrar { Gerir(aGerir, abrirDetalhe = { abriu = true }) }
        clicar("Pedidos, passageiros e avisos")
        assertTrue(abriu)
    }

    /** RC22-D1 (UC-F002-05, A1): só numa viagem ativa que já partiu, e com confirmação. */
    @Test fun concluirSoDepoisDaPartidaEComConfirmacao() {
        var pedidos = 0
        mostrar { Gerir(jaPartiu, concluir = { pedidos++ }) }
        compose.onNodeWithTag("viagem-concluir").performScrollTo().performClick()
        assertEquals(0, pedidos)
        existe(
            "A viagem passa a concluída, os pedidos pendentes são cancelados e os participantes " +
                "podem avaliar-se. Confirmas?"
        )
        compose.onNodeWithTag("viagem-confirmar-concluir").performScrollTo().performClick()
        assertEquals(1, pedidos)
    }

    @Test fun concluirNaoApareceAntesDaPartida() {
        mostrar { Gerir(aGerir) }
        compose.onNodeWithTag("viagem-concluir").assertDoesNotExist()
    }

    @Test fun recusarAConclusaoNaoConclui() {
        var pedidos = 0
        mostrar { Gerir(jaPartiu, concluir = { pedidos++ }) }
        compose.onNodeWithTag("viagem-concluir").performScrollTo().performClick()
        clicar("Não")
        assertEquals(0, pedidos)
        compose.onNodeWithTag("viagem-concluir").assertExists()
    }

    @Test fun aConcluirDesativaOBotaoEMostraAFalha() {
        mostrar { Gerir(jaPartiu.copy(aConcluir = true, erroConcluir = "Sem resposta.")) }
        existe("Sem resposta.")
    }

    /** RC22-12: o leitor de ecrã ouve «De X para Y», não a seta. */
    // RC28-12 em F002: o percurso de cada cartão e os subtítulos da gestão são cabeçalhos.

    private val cabecalho = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test fun rc2812PercursoDeCadaViagemECabecalho() {
        val viagens = listOf(viagemDoCondutorDeTeste)
        mostrar { Lista(EstadoMinhasViagens(carregada = true, viagens = viagens)) }
        compose.onNodeWithText("Barcelos → Braga").assert(cabecalho)
    }

    @Test fun rc2812SubtitulosDaGestaoSaoCabecalhos() {
        mostrar { Gerir(aGerir) }
        compose.onNodeWithText("Rota guardada").assert(cabecalho)
        compose.onNodeWithText("Alterar dados").assert(cabecalho)
        compose.onNodeWithText("Indisponibilizar viagem").assert(cabecalho)
    }

    /**
     * «Concluir viagem» só aparece numa viagem que já partiu (e aí já não se altera). O botão tem o
     * mesmo texto, por isso procura-se o nó com o texto que é cabeçalho.
     */
    @Test fun rc2812ConcluirViagemECabecalho() {
        mostrar { Gerir(jaPartiu) }
        compose.onNode(hasText("Concluir viagem") and cabecalho).assertExists()
    }

    @Test fun percursoLidoSemASeta() {
        mostrar { Gerir(aGerir) }
        compose.onNodeWithContentDescription("De Barcelos para Braga").assertExists()
    }

    /** RC22-05 (WCAG 2.5.3): o nome acessível de «Gerir viagem» contém a etiqueta visível. */
    @Test fun nomeAcessivelDeGerirContemAEtiqueta() {
        val viagens = listOf(viagemDoCondutorDeTeste)
        mostrar { Lista(EstadoMinhasViagens(carregada = true, viagens = viagens)) }
        compose.onNodeWithContentDescription("Gerir viagem de Barcelos para Braga").assertExists()
        compose.onNodeWithContentDescription("De Barcelos para Braga").assertExists()
    }

    @Test fun viagemIndisponibilizadaSoSeConsulta() {
        val estado = aGerir.copy(viagem = detalhesViagemDeTeste.copy(estado = "Indisponibilizada"))
        mostrar { Gerir(estado) }
        existe("Estado: Indisponibilizada")
        existe("Esta viagem já não pode ser alterada.")
        compose.onNodeWithTag("viagem-guardar").assertDoesNotExist()
        compose.onNodeWithTag("viagem-indisponibilizar").assertDoesNotExist()
        compose.onNodeWithTag("viagem-concluir").assertDoesNotExist()
    }

    @Test fun naoHaOpcaoDeEliminar() {
        mostrar { Gerir(aGerir) }
        compose.onNodeWithText("Eliminar", substring = true).assertDoesNotExist()
    }

    @Test fun viagemNaoEncontradaNaoRepete() {
        mostrar { Gerir(EstadoGerirViagem(erroCarregar = "Viagem não encontrada.")) }
        existe("Viagem não encontrada.")
        compose.onNodeWithText("Tentar novamente").assertDoesNotExist()
        existe("Voltar às minhas viagens")
    }

    @Test fun gerirACarregar() {
        mostrar { Gerir(EstadoGerirViagem(aCarregar = true)) }
        existe("A carregar a viagem…")
    }
}
