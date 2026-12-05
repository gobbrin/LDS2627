package pt.ipca.g15.campuscarpool.sistema

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import pt.ipca.g15.campuscarpool.CampusCarpoolApplication

/** Regra do Compose com a atividade principal, como a criam os testes de sistema. */
typealias RegraDaApp<A> = AndroidComposeTestRule<ActivityScenarioRule<A>, A>

/**
 * Pesquisa pelo ecrã (RF-F003-01): abre «Pesquisar e participar» se preciso, escreve a origem e
 * o destino (vazios = sem filtro) e toca em «Pesquisar». Não espera pelo resultado.
 */
fun ComposeTestRule.pesquisar(origem: String, destino: String = "") {
    if (!haTexto("Pesquisar")) tocar("Pesquisar e participar")
    escrever("comunidade-Origem", origem)
    escrever("comunidade-Destino", destino)
    tocar("Pesquisar")
}

/**
 * Pesquisa a viagem pela origem (única em cada teste), espera por «1 viagem encontrada», abre o
 * detalhe e espera que a rota acabe de carregar (o mapa ou o erro da rota à vista).
 */
fun ComposeTestRule.abrirDetalhePelaPesquisa(viagem: ViagemDeTeste) {
    pesquisar(viagem.origem)
    esperarTexto("1 viagem encontrada")
    tocar("Consultar detalhe")
    esperarTexto("Detalhe da viagem")
    esperarTextoQueContem("Custo indicativo:")
    esperarQueDesapareca("… km · … min")
}

/**
 * Troca a conta da app: termina a sessão local (como faria a expiração do token) e inicia sessão
 * com `conta` no ecrã de entrada, que a app abre sozinha.
 */
fun ComposeTestRule.trocarDeConta(conta: Conta) {
    val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    (contexto.applicationContext as CampusCarpoolApplication).container.sessao.terminar()
    waitUntil(ESPERA_MAXIMA) { textoDoCampo("login-email") != null }
    escrever("login-email", conta.email)
    escrever("login-password", conta.palavraPasse)
    tocarNaEtiqueta("login-submit")
    esperarTexto("Terminar sessão")
}

/**
 * Mapa (osmdroid) que a app desenhou no ecrã: os pontos de cada linha e o número de marcadores.
 * O mapa é uma `View` Android dentro do Compose, fora da árvore de semântica, por isso lê-se da
 * hierarquia de vistas da atividade. Os mosaicos do OpenStreetMap não carregam (o emulador não
 * tem Internet), mas a linha e os marcadores são desenhados na mesma.
 */
data class MapaDesenhado(val linhas: List<List<Pair<Double, Double>>>, val marcadores: Int)

/** Lê o mapa da rota desenhado no ecrã atual; espera até a linha estar desenhada. */
fun <A : ComponentActivity> RegraDaApp<A>.mapaDesenhado(): MapaDesenhado {
    var mapa = MapaDesenhado(emptyList(), 0)
    waitUntil(ESPERA_MAXIMA) {
        mapa = mapaNoEcra()
        mapa.linhas.isNotEmpty()
    }
    return mapa
}

/** Lê uma vez, sem esperar, as linhas e os marcadores dos mapas do ecrã atual. */
fun <A : ComponentActivity> RegraDaApp<A>.mapaNoEcra(): MapaDesenhado {
    var mapa = MapaDesenhado(emptyList(), 0)
    activityRule.scenario.onActivity { mapa = lerMapa(it.window.decorView) }
    return mapa
}

/** Junta as linhas e os marcadores de todos os `MapView` dentro de `raiz`. */
private fun lerMapa(raiz: View): MapaDesenhado {
    val mapas = mutableListOf<MapView>()
    procurarMapas(raiz, mapas)
    val camadas = mapas.flatMap { it.overlays }
    val linhas = camadas.filterIsInstance<Polyline>().map { linha ->
        linha.actualPoints.map { it.latitude to it.longitude }
    }
    return MapaDesenhado(linhas, camadas.count { it is Marker })
}

/** Percorre a hierarquia de vistas e guarda os `MapView` encontrados. */
private fun procurarMapas(vista: View, mapas: MutableList<MapView>) {
    if (vista is MapView) mapas.add(vista)
    if (vista is ViewGroup) {
        for (i in 0 until vista.childCount) procurarMapas(vista.getChildAt(i), mapas)
    }
}

/** A `geometria` de uma rota da API (pares [latitude, longitude]) como lista de pares. */
fun geometriaDaApi(geometria: JSONArray): List<Pair<Double, Double>> = List(geometria.length()) {
    val par = geometria.getJSONArray(it)
    par.getDouble(0) to par.getDouble(1)
}

/** Falha se as duas linhas não tiverem os mesmos pontos, pela mesma ordem. */
fun assertMesmaLinha(esperada: List<Pair<Double, Double>>, desenhada: List<Pair<Double, Double>>) {
    assertEquals("Número de pontos da linha.", esperada.size, desenhada.size)
    esperada.zip(desenhada).forEachIndexed { i, (a, b) ->
        assertEquals("Latitude do ponto $i.", a.first, b.first, 1e-9)
        assertEquals("Longitude do ponto $i.", a.second, b.second, 1e-9)
    }
}
