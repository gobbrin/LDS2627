package pt.ipca.g15.campuscarpool

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.google.gson.Gson
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.AvisoDaViagem
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.ui.comunidade.AvisosScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.AvisosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import retrofit2.Response

/**
 * RNF-SEG-12 (TSM-059): o texto escrito por outros utilizadores aparece tal como foi escrito,
 * sem ser interpretado como HTML, nos ecrãs S08 (pesquisa, conversa, avisos, notificações).
 * Payloads X1 a X4 do plano de testes mobile, §6. A aplicação não usa `WebView` e o `Text` do
 * Compose não interpreta etiquetas: estes testes são a prova pedida no plano (§11).
 */
@RunWith(RobolectricTestRunner::class)
class XssEcrasTest {
    @get:Rule val compose = createComposeRule()
    private val api = ComunidadeApiFalsa()

    private val payloads = listOf(
        "<script>alert(1)</script>",
        "<img src=x onerror=alert(1)>",
        "\"><svg onload=alert(1)>",
        "<b>negrito</b>"
    )

    /** O texto como valor JSON (com aspas e escapes), para montar as respostas da API. */
    private fun json(texto: String) = Gson().toJson(texto)

    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { conteudo() }
            }
        }
        compose.waitForIdle()
    }

    /** Cada payload aparece literalmente, com as etiquetas, como texto visível. */
    private fun todosAparecemComoTexto() = payloads.forEach {
        compose.onNodeWithText(it, substring = true).assertExists()
    }

    @Test fun pesquisaMostraOrigemComoTexto() {
        val viagens = payloads.mapIndexed { i, p ->
            "{\"id\":\"V$i\",\"origem\":${json(p)},\"destino\":\"Braga\"," +
                "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2,\"condutor\":null}"
        }
        api.pesquisaResposta = Response.success(
            daApi("{\"total\":4,\"pagina\":1,\"tamanho\":20,\"viagens\":$viagens}")
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        compose.onNodeWithTag("comunidade-Origem").performTextInput("Barcelos")
        compose.onNodeWithText("Pesquisar").performScrollTo().performClick()
        compose.waitForIdle()
        todosAparecemComoTexto()
    }

    @Test fun conversaMostraMensagensComoTexto() {
        val mensagens = payloads.mapIndexed { i, p ->
            "{\"id\":\"M$i\",\"remetenteId\":\"$CONDUTOR\",\"destinatarioId\":\"$PASSAGEIRO\"," +
                "\"conteudo\":${json(p)},\"enviadoEm\":\"2026-11-20T10:0$i:00Z\"}"
        }
        api.mensagensResposta = Response.success(listaDaApi<MensagemIndividual>("$mensagens"))
        val vm = ConversaVm(api) { PASSAGEIRO }
        compose.setContent {
            MaterialTheme {
                ConversaScreen(CONDUTOR, "Carla", {}, vm, false)
            }
        }
        compose.waitForIdle()
        todosAparecemComoTexto()
    }

    @Test fun avisosMostramOConteudoComoTexto() {
        val avisos = payloads.mapIndexed { i, p ->
            "{\"id\":\"A$i\",\"conteudo\":${json(p)},\"criadoEm\":\"2026-11-20T10:00:00Z\"}"
        }
        api.avisosResposta = Response.success(listaDaApi<AvisoDaViagem>("$avisos"))
        val vm = AvisosVm(api) { PASSAGEIRO }
        mostrar { AvisosScreen(ID_VIAGEM, false, true, vm) }
        todosAparecemComoTexto()
    }

    @Test fun notificacoesMostramOConteudoComoTexto() {
        val itens = payloads.mapIndexed { i, p ->
            "{\"id\":\"N$i\",\"viagemId\":\"$ID_VIAGEM\",\"tipo\":\"NovaMensagem\"," +
                "\"titulo\":\"Nova mensagem\",\"conteudo\":${json(p)}," +
                "\"criadaEm\":\"2026-11-20T10:00:00Z\",\"lidaEm\":null}"
        }
        api.notificacoesResposta = Response.success(
            daApi("{\"itens\":$itens,\"pagina\":1,\"naoLidas\":4,\"totalPaginas\":1}")
        )
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { false })
        }
        todosAparecemComoTexto()
    }
}
