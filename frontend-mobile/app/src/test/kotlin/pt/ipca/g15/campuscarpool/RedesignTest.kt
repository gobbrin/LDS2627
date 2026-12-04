package pt.ipca.g15.campuscarpool

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.domain.model.ViagemDoCondutor
import pt.ipca.g15.campuscarpool.ui.CampoTexto
import pt.ipca.g15.campuscarpool.ui.CampusTheme
import pt.ipca.g15.campuscarpool.ui.inicio.InicioScreen
import pt.ipca.g15.campuscarpool.ui.inicio.proximasViagens

@RunWith(RobolectricTestRunner::class)
class RedesignTest {
    @get:Rule val compose = createComposeRule()

    @Test fun temaEscuroTemContrasteNoCampoEPermiteAlternarAVisibilidade() {
        var fundo = Color.Transparent
        var texto = Color.Transparent
        compose.setContent {
            CampusTheme(escuro = true) {
                val cores = MaterialTheme.colorScheme
                SideEffect {
                    fundo = cores.surface
                    texto = cores.onSurface
                }
                CampoTexto("exemplo", {}, "Palavra-passe", "teste", true, oculto = true)
            }
        }
        compose.onNodeWithText("Mostrar").performClick()
        compose.onNodeWithText("Ocultar").performClick()
        compose.onNodeWithText("Mostrar").assertExists()
        assertTrue((texto.luminance() + 0.05f) / (fundo.luminance() + 0.05f) >= 4.5f)
    }

    @Test fun inicioClaroMostraNomeEViagemEDistinguePesquisarECriar() {
        var pesquisas = 0
        var criacoes = 0
        val viagem = ViagemDoCondutor("v1", "Braga", "IPCA", "2027-01-02T10:00:00Z", 3, 2)
        compose.setContent {
            CampusTheme(escuro = false) {
                InicioScreen(
                    true, {}, {}, {}, {}, {}, false,
                    pesquisar = { pesquisas++ },
                    criarViagem = { criacoes++ },
                    nome = "Ana Maria",
                    proximas = listOf(viagem),
                    resumoDisponivel = true
                )
            }
        }
        compose.onNodeWithText("Olá, Ana!").assertExists()
        compose.onNodeWithText("Pesquisar viagens").performScrollTo().performClick()
        compose.onNodeWithText("Criar viagem").performScrollTo().performClick()
        compose.onNodeWithText("Próximas viagens que ofereces").performScrollTo().assertExists()
        assertEquals(1, pesquisas)
        assertEquals(1, criacoes)
    }

    /** O resumo do início deixa de fora as viagens já partidas e mostra as 2 mais próximas. */
    @Test fun proximasViagensIgnoraAsJaPartidasEOrdenaPelaPartida() {
        val agora = Instant.parse("2027-01-02T12:00:00Z")
        fun viagem(id: String, partida: String) = ViagemDoCondutor(id, "A", "B", partida, 3, 3)
        val viagens = listOf(
            viagem("partida", "2027-01-02T11:00:00Z"),
            viagem("depois", "2027-01-04T08:00:00Z"),
            viagem("invalida", "sem data"),
            viagem("primeira", "2027-01-02T13:00:00Z"),
            viagem("terceira", "2027-01-05T08:00:00Z")
        )
        assertEquals(
            listOf("primeira", "depois"),
            proximasViagens(viagens, agora).map { it.id }
        )
    }
}
