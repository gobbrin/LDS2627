package pt.ipca.g15.campuscarpool

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import pt.ipca.g15.campuscarpool.ui.viagens.EstadoGerirViagem
import pt.ipca.g15.campuscarpool.ui.viagens.GerirViagemScreen

/**
 * RC22-03: num telemóvel de 360 dp com o tipo de letra a 200 %, os botões «Cancelar» e «Não» da
 * gestão da viagem continuam legíveis. Usa os gráficos nativos do Robolectric, porque só assim o
 * texto é medido como num telemóvel (sem eles, o texto tem largura 0 e o teste passaria sempre).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextoAmpliadoViagensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /**
     * O texto do botão cabe numa linha: não ficou espremido ao lado de outro botão, partido
     * letra a letra ou com largura quase nula.
     */
    private fun cabeNumaLinha(texto: String) {
        val no = compose.onNodeWithText(texto, useUnmergedTree = true)
            .performScrollTo()
            .fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        no.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals("«$texto» partido em várias linhas", 1, layouts.single().lineCount)
    }

    @Test fun cancelarENaoCabemComLetraA200PorCento() {
        compose.setContent {
            val atual = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(atual.density, fontScale = 2f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(360.dp)) {
                        GerirViagemScreen(
                            EstadoGerirViagem(viagem = detalhesViagemDeTeste, versao = 1),
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {}
                        )
                    }
                }
            }
        }
        cabeNumaLinha("Cancelar")
        compose.onNodeWithTag("viagem-indisponibilizar").performScrollTo().performClick()
        cabeNumaLinha("Não")
    }
}
