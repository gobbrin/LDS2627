package pt.ipca.g15.campuscarpool

import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.ui.comunidade.LinhaDosPontos
import pt.ipca.g15.campuscarpool.ui.comunidade.MapaRota

/**
 * Desenho A, passo A2 (`9-m4/61-desenho-a.md`, decisões 2 e 8b): os marcadores do mapa numerados
 * e coloridos (partida e destino escuros, pontos dos passageiros brancos), a linha verde-escura,
 * tracejada quando é aproximada, e a lista dos pontos em linha numerada, com o mesmo número do
 * marcador e só o tipo do ponto. Usa os gráficos nativos do Robolectric para ler os píxeis dos
 * ícones dos marcadores.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapaEPontosDesenhoATest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** Cor escura do tema da app (`MainActivity`), a da linha e dos nós. */
    private val escura = Color(0xFF173C33)

    /** Rota com a partida, uma recolha, uma saída de passageiro e o destino. */
    private fun rota(aproximada: Boolean): RotaDaViagem = daApi(
        "{\"pontosOrdenados\":[" +
            "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
            "\"latitude\":41.53,\"longitude\":-8.61}," +
            "{\"ordem\":1,\"tipo\":\"Recolha\",\"local\":\"Rua A\"," +
            "\"latitude\":41.54,\"longitude\":-8.50}," +
            "{\"ordem\":2,\"tipo\":\"DestinoPassageiro\",\"local\":\"Rua B\"," +
            "\"latitude\":41.545,\"longitude\":-8.45}," +
            "{\"ordem\":3,\"tipo\":\"DestinoViagem\",\"local\":\"Braga\"," +
            "\"latitude\":41.55,\"longitude\":-8.42}]," +
            "\"geometria\":[[41.53,-8.61],[41.54,-8.50],[41.55,-8.42]]," +
            "\"geometriaAproximada\":$aproximada}"
    )

    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = escura)) {
                Column { conteudo() }
            }
        }
        compose.waitForIdle()
    }

    /** O `MapView` do osmdroid dentro da janela (o `AndroidView` do `MapaRota`). */
    private fun mapa(): MapView {
        val encontrado = procurarMapa(compose.activity.window.decorView)
        assertNotNull("MapView não encontrado", encontrado)
        return encontrado!!
    }

    private fun procurarMapa(v: View): MapView? {
        if (v is MapView) return v
        if (v !is ViewGroup) return null
        for (i in 0 until v.childCount) {
            procurarMapa(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** Topo do ponto da lista com a descrição `descricao` (o que o TalkBack lê). */
    private fun topo(descricao: String): Dp =
        compose.onNodeWithContentDescription(descricao).getUnclippedBoundsInRoot().top

    // ---------- Lista dos pontos ----------

    /** Número = número do marcador; o local e o tipo, sem dizer de quem é o ponto (decisão 2). */
    @Test fun listaNumeradaComOLocalEOTipoDeCadaPonto() {
        mostrar { LinhaDosPontos(rota(false).pontosOrdenados!!) }
        compose.onNodeWithContentDescription("1. Barcelos (Partida)")
            .assert(hasText("1"))
            .assert(hasText("Barcelos"))
            .assert(hasText("Partida"))
        compose.onNodeWithContentDescription("2. Rua A (Recolha de passageiro)")
            .assert(hasText("2"))
            .assert(hasText("Rua A"))
            .assert(hasText("Recolha de passageiro"))
        compose.onNodeWithContentDescription("3. Rua B (Saída de passageiro)").assert(hasText("3"))
        compose.onNodeWithContentDescription("4. Braga (Destino)").assert(hasText("4"))
        compose.onNodeWithText("o teu ponto", substring = true).assertDoesNotExist()
    }

    @Test fun listaSegueAOrdemDaViagem() {
        mostrar { LinhaDosPontos(rota(false).pontosOrdenados!!) }
        val primeiro = topo("1. Barcelos (Partida)")
        val segundo = topo("2. Rua A (Recolha de passageiro)")
        val terceiro = topo("3. Rua B (Saída de passageiro)")
        val quarto = topo("4. Braga (Destino)")
        assertTrue(primeiro < segundo && segundo < terceiro && terceiro < quarto)
    }

    @Test fun mapaMostraALegendaEALinhaDosPontosPorBaixo() {
        mostrar { MapaRota(rota(false)) }
        compose.onNodeWithText("Traçado rodoviário", substring = true).assertExists()
        compose.onNodeWithContentDescription("4. Braga (Destino)").assertExists()
    }

    // ---------- Marcadores e linha no mapa ----------

    @Test fun umMarcadorNumeradoPorPontoComOTextoDaLista() {
        mostrar { MapaRota(rota(false)) }
        val marcadores = mapa().overlays.filterIsInstance<Marker>()
        assertEquals(4, marcadores.size)
        assertEquals("1. Barcelos (Partida)", marcadores[0].title)
        assertEquals("2. Rua A (Recolha de passageiro)", marcadores[1].title)
        assertEquals("4. Braga (Destino)", marcadores[3].title)
    }

    /**
     * Decisão 8b: partida e destino com o círculo escuro; recolhas e saídas com o círculo branco.
     * Lê o píxel do ícone a 5 dp do topo, ao centro: dentro do círculo, fora do contorno e do
     * número.
     */
    @Test fun partidaEDestinoEscurosEPontosDosPassageirosBrancos() {
        mostrar { MapaRota(rota(false)) }
        val dp = compose.activity.resources.displayMetrics.density
        val fundos = mapa().overlays.filterIsInstance<Marker>().map { marcador ->
            val imagem = (marcador.icon as BitmapDrawable).bitmap
            imagem.getPixel(imagem.width / 2, (5 * dp).toInt())
        }
        val branco = android.graphics.Color.WHITE
        assertEquals(listOf(escura.toArgb(), branco, branco, escura.toArgb()), fundos)
    }

    @Test fun linhaVerdeEscuraContinuaQuandoSegueAsEstradas() {
        mostrar { MapaRota(rota(false)) }
        val linha = mapa().overlays.filterIsInstance<Polyline>().single()
        assertEquals(escura.toArgb(), linha.outlinePaint.color)
        assertNull(linha.outlinePaint.pathEffect)
    }

    @Test fun linhaTracejadaQuandoEAproximada() {
        mostrar { MapaRota(rota(true)) }
        val linha = mapa().overlays.filterIsInstance<Polyline>().single()
        assertEquals(escura.toArgb(), linha.outlinePaint.color)
        assertNotNull(linha.outlinePaint.pathEffect)
        compose.onNodeWithText("Traçado aproximado", substring = true).assertExists()
    }

    /** Com pontas e junções retas, a geometria densa da HERE saía com farpas (visto no emulador). */
    @Test fun linhaComPontasEJuncoesRedondasComoNoWeb() {
        mostrar { MapaRota(rota(false)) }
        val tinta = mapa().overlays.filterIsInstance<Polyline>().single().outlinePaint
        assertEquals(Paint.Cap.ROUND, tinta.strokeCap)
        assertEquals(Paint.Join.ROUND, tinta.strokeJoin)
        assertTrue(tinta.isAntiAlias)
    }
}
