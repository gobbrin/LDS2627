package pt.ipca.g15.campuscarpool

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import pt.ipca.g15.campuscarpool.ui.perfil.EditarPerfilScreen
import pt.ipca.g15.campuscarpool.ui.perfil.EstadoPerfil

/**
 * Texto ampliado nos ecrãs da comunidade e na edição do perfil (RC23-21, RC27-14, RC28-16): num
 * telemóvel de 360 dp com o tipo de letra a 200 %, os botões lado a lado continuam legíveis.
 * Como o `TextoAmpliadoViagensTest`, usa os gráficos nativos do Robolectric (sem eles, o texto
 * tem largura 0 e o teste passaria sempre).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextoAmpliadoComunidadeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val api = ComunidadeApiFalsa()

    /** Mostra `conteudo` com 360 dp de largura e a letra a 200 %; `deslizar` para ecrãs sem `Pagina`. */
    private fun ampliado(deslizar: Boolean = true, conteudo: @Composable () -> Unit) {
        compose.setContent {
            val atual = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(atual.density, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        if (deslizar) {
                            Column(Modifier.verticalScroll(rememberScrollState())) { conteudo() }
                        } else {
                            conteudo()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** O texto do botão cabe numa linha: não ficou espremido ao lado de outro. */
    private fun cabeNumaLinha(texto: String) {
        val no = compose.onNodeWithText(texto, useUnmergedTree = true)
            .performScrollTo()
            .fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        no.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals("«$texto» partido em várias linhas", 1, layouts.single().lineCount)
    }

    /** RC23-21: «Seguinte» da pesquisa. */
    @Test fun pesquisaSeguinteCabe() {
        val vm = PesquisaVm(api) { PASSAGEIRO }
        ampliado { PesquisaScreen({}, {}, vm) }
        cabeNumaLinha("Seguinte")
    }

    /** RC27-14: «Seguinte» do histórico. */
    @Test fun historicoSeguinteCabe() {
        val vm = HistoricoVm(api) { PASSAGEIRO }
        ampliado { HistoricoScreen({}, vm) }
        cabeNumaLinha("Seguinte")
    }

    /** RC27-14: os botões 1 a 5 das avaliações. */
    @Test fun avaliacoesCincoCabe() {
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        ampliado { AvaliacoesScreen(ID_VIAGEM, vm) }
        cabeNumaLinha("5")
    }

    /** RC28-16: «Cancelar» da edição do perfil. */
    @Test fun edicaoDoPerfilCancelarCabe() {
        ampliado(deslizar = false) {
            EditarPerfilScreen(EstadoPerfil(perfil = perfilDeTeste), {
            }, { _, _, _ -> }, { _, _ -> }, {}, {})
        }
        cabeNumaLinha("Cancelar")
    }
}
