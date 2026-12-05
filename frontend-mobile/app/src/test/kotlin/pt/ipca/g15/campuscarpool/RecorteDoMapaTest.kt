package pt.ipca.g15.campuscarpool

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.ui.comunidade.MapaRota

/**
 * P2-D1: o mapa da rota (osmdroid dentro do Compose) não pode desenhar fora da sua área.
 * Sem recorte, os mosaicos passavam para a margem direita e por cima da legenda.
 * Usa os gráficos nativos do Robolectric para ler os píxeis do ecrã desenhado.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecorteDoMapaTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val rota = daApi<RotaDaViagem>(
        "{\"pontosOrdenados\":[" +
            "{\"ordem\":1,\"tipo\":\"Origem\",\"local\":\"Felgueiras\"," +
            "\"latitude\":41.36,\"longitude\":-8.19}," +
            "{\"ordem\":2,\"tipo\":\"Destino\",\"local\":\"Porto\"," +
            "\"latitude\":41.15,\"longitude\":-8.59}]," +
            "\"geometria\":[[41.36,-8.19],[41.25,-8.40],[41.15,-8.59]]," +
            "\"geometriaAproximada\":false}"
    )

    @Test fun mapaNaoDesenhaNasMargensDaPagina() {
        // Página branca com 16 dp de margem, como a `Pagina` do detalhe da viagem.
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                MapaRota(rota)
            }
        }
        compose.waitForIdle()
        // Desenha a janela inteira num bitmap, pelo mesmo caminho de desenho do ecrã.
        val janela = compose.activity.window.decorView
        val imagem = Bitmap.createBitmap(janela.width, janela.height, Bitmap.Config.ARGB_8888)
        janela.draw(Canvas(imagem))
        val dp = compose.density.density
        // Antes da correção, os mosaicos cinzentos enchiam as duas margens de 16 dp.
        val margemEsquerda = (8 * dp).toInt()
        val margemDireita = imagem.width - (8 * dp).toInt()
        assertEquals("margem esquerda pintada", 0, pintadosNaColuna(imagem, margemEsquerda, dp))
        assertEquals("margem direita pintada", 0, pintadosNaColuna(imagem, margemDireita, dp))
    }

    /** Conta os píxeis não brancos na coluna `x`, à altura do mapa (300 dp a partir dos 16 dp). */
    private fun pintadosNaColuna(imagem: Bitmap, x: Int, dp: Float): Int {
        var pintados = 0
        var y = (20 * dp).toInt()
        while (y < (312 * dp).toInt()) {
            if (imagem.getPixel(x, y) != android.graphics.Color.WHITE) pintados++
            y += (4 * dp).toInt().coerceAtLeast(1)
        }
        return pintados
    }
}
