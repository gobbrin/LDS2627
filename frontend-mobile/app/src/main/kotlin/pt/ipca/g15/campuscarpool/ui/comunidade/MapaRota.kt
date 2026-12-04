package pt.ipca.g15.campuscarpool.ui.comunidade

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import pt.ipca.g15.campuscarpool.data.remote.PontoDaRota
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.ui.CINZENTO_TEXTO

/**
 * Mapa da rota (RF-F008-07): um marcador numerado por ponto, a linha `geometria` e, por baixo, a
 * lista dos pontos em linha numerada (`LinhaDosPontos`), que serve também sem rede (quando os
 * mosaicos do OpenStreetMap não carregam). Desenho A, passo A2: o número e a cor de cada
 * marcador são os do nó da lista; a linha é verde-escura e tracejada quando é aproximada.
 * Usa-se no detalhe da viagem, na gestão do condutor e no resultado das simulações.
 */
@Composable
fun MapaRota(rota: RotaDaViagem) {
    val marcadores = remember(rota) { marcadoresDoMapa(rota) }
    val linha = remember(rota) { linhaDoMapa(rota) }
    // Cor escura fixa do percurso (#173C33), a mesma da lista dos pontos; não segue o tema, para
    // os números brancos dos nós continuarem legíveis no tema escuro.
    val corEscura = COR_DO_PERCURSO.toArgb()
    var mapa by remember { mutableStateOf<MapView?>(null) }
    // Última rota desenhada: o `update` corre em cada recomposição do ecrã, mas só se redesenha
    // (e volta a enquadrar) quando a rota muda; assim não se desfaz o arrasto nem o zoom do
    // utilizador (RC23-17).
    val desenhada = remember { RotaDesenhada() }
    // Ao sair do ecrã, o MapView liberta os mosaicos e as tarefas em fundo.
    DisposableEffect(Unit) {
        onDispose {
            mapa?.onPause()
            mapa?.onDetach()
        }
    }
    AndroidView(
        // O MapView desenha mosaicos inteiros, maiores do que a vista, e conta com o recorte
        // da vista-mãe; dentro do Compose ninguém recorta, por isso o mapa passava por trás da
        // legenda e saía do ecrã (P2-D1). `clipToBounds` limita o desenho aos 300 dp do mapa.
        modifier = Modifier.fillMaxWidth().height(300.dp).clipToBounds(),
        factory = { context ->
            // O OpenStreetMap exige um agente identificável em cada pedido de mosaicos.
            Configuration.getInstance().userAgentValue = "CampusCarpool (${context.packageName})"
            MapView(context).apply {
                // O mapa base é OpenStreetMap (não usa uma chave Google Maps).
                setTileSource(TileSourceFactory.MAPNIK)
                setUseDataConnection(true)
                setMultiTouchControls(true)
                controller.setZoom(11.0)
                onResume()
                mapa = this
            }
        },
        update = { m ->
            if (desenhada.rota != rota) {
                desenharRota(m, marcadores, linha, rota.geometriaAproximada, corEscura)
                desenhada.rota = rota
            }
        }
    )
    Text(legendaDaRota(rota))
    LinhaDosPontos(rota.pontosOrdenados.orEmpty())
}

/** Guarda a última rota desenhada num `MapView` (ver `MapaRota`). */
private class RotaDesenhada {
    var rota: RotaDaViagem? = null
}

/**
 * Limpa o mapa e desenha a linha (se tiver dois pontos ou mais), os marcadores numerados e o
 * enquadramento de todos os pontos. `aproximada` é a `geometriaAproximada` da rota e `corEscura`
 * a cor da linha e dos nós (ARGB).
 */
private fun desenharRota(
    m: MapView,
    marcadores: List<MarcadorDoMapa>,
    linha: List<GeoPoint>,
    aproximada: Boolean,
    corEscura: Int
) {
    m.overlays.clear()
    if (linha.size > 1) {
        m.overlays.add(linhaDaRota(m, linha, aproximada, corEscura))
    }
    for (marcador in marcadores) {
        m.overlays.add(marcadorDoPonto(m, marcador, corEscura))
    }
    val todos = linha + marcadores.map { it.posicao }
    if (todos.isNotEmpty()) {
        m.controller.setCenter(todos.first())
        if (todos.size > 1) {
            // O enquadramento só funciona depois de o mapa ter tamanho, por isso vai no `post`.
            m.post { m.zoomToBoundingBox(BoundingBox.fromGeoPoints(todos), true, 32) }
        }
    }
    m.invalidate()
}

/**
 * Linha da rota no mapa, como no web: verde-escura (`corEscura`), 4 dp de largura, contínua
 * quando segue as estradas e tracejada quando são só retas entre os pontos (`aproximada`, a
 * `geometriaAproximada` da API). Recebe o mapa (para a densidade do ecrã) e os pontos da linha.
 */
private fun linhaDaRota(
    m: MapView,
    pontos: List<GeoPoint>,
    aproximada: Boolean,
    corEscura: Int
): Polyline {
    val dp = m.resources.displayMetrics.density
    return Polyline(m).apply {
        setPoints(pontos)
        outlinePaint.color = corEscura
        outlinePaint.strokeWidth = 4 * dp
        // Pontas e junções redondas, como no web: a geometria tem muitos troços curtos e, com as
        // pontas retas, a linha saía com farpas e falhas.
        outlinePaint.strokeCap = Paint.Cap.ROUND
        outlinePaint.strokeJoin = Paint.Join.ROUND
        outlinePaint.isAntiAlias = true
        // Traços de 8 dp com intervalos de 8 dp (no web, `dashArray: '8 8'`).
        if (aproximada) outlinePaint.pathEffect = DashPathEffect(floatArrayOf(8 * dp, 8 * dp), 0f)
    }
}

/**
 * Marcador de um ponto: o círculo numerado (`iconeDoPonto`) centrado na posição, e o texto do
 * ponto («1. Braga (Partida)») no balão que abre ao tocar.
 */
private fun marcadorDoPonto(m: MapView, marcador: MarcadorDoMapa, corEscura: Int): Marker =
    Marker(m).apply {
        position = marcador.posicao
        title = marcador.texto
        icon = iconeDoPonto(m.resources, marcador.numero, marcador.extremo, corEscura)
        // O centro do círculo fica sobre o ponto (por omissão o osmdroid usa a ponta de baixo).
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
    }

/**
 * Ícone do marcador, igual ao nó da lista (`NoDoPonto`): um círculo de 27 dp com contorno escuro
 * de 3 dp e o número a negrito. Partida e destino (`extremo`) com o fundo escuro e o número
 * branco; os pontos dos passageiros com o fundo branco e o número escuro (desenho A, 8b; sem
 * verde-lima). Desenhado num bitmap porque o osmdroid recebe o ícone como imagem.
 */
private fun iconeDoPonto(
    resources: Resources,
    numero: Int,
    extremo: Boolean,
    corEscura: Int
): BitmapDrawable {
    val dp = resources.displayMetrics.density
    val lado = (27 * dp).toInt()
    val centro = lado / 2f
    val contorno = 3 * dp
    val imagem = createBitmap(lado, lado)
    val tela = Canvas(imagem)
    val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    // 1) Fundo do círculo.
    pincel.color = if (extremo) corEscura else android.graphics.Color.WHITE
    tela.drawCircle(centro, centro, centro, pincel)
    // 2) Contorno escuro, por dentro do círculo.
    pincel.style = Paint.Style.STROKE
    pincel.strokeWidth = contorno
    pincel.color = corEscura
    tela.drawCircle(centro, centro, centro - contorno / 2, pincel)
    // 3) Número centrado (a linha de base desce meia altura do texto).
    pincel.style = Paint.Style.FILL
    pincel.color = if (extremo) android.graphics.Color.WHITE else corEscura
    pincel.textSize = 12 * dp
    pincel.typeface = Typeface.DEFAULT_BOLD
    pincel.textAlign = Paint.Align.CENTER
    val base = centro - (pincel.descent() + pincel.ascent()) / 2
    tela.drawText(numero.toString(), centro, base, pincel)
    return imagem.toDrawable(resources)
}

/**
 * Lista dos pontos da rota numa linha vertical com nós numerados (desenho A, passo A2; como o
 * `app-pontos-rota` do web). O número e a cor de cada nó são os do marcador no mapa (RC23-18):
 * partida e destino com o nó escuro, recolhas e saídas de passageiros com o nó branco. Cada ponto
 * mostra o local em destaque e o tipo por baixo, sem dizer de quem é (decisão 2). Para o TalkBack
 * cada ponto é um só elemento, com o texto do marcador («2. Braga (Destino)»).
 * Recebe os pontos já pela ordem da viagem.
 */
@Composable
fun LinhaDosPontos(pontos: List<PontoDaRota>) {
    // Preenchimento dos nós e números: a cor fixa do percurso, legível nos dois temas. Troço e
    // contorno: a cor principal do tema, que se destaca do fundo também no tema escuro.
    val corEscura = COR_DO_PERCURSO
    val corDaLinha = MaterialTheme.colorScheme.primary
    Column {
        pontos.forEachIndexed { i, p ->
            val ultimo = i == pontos.lastIndex
            Row(
                // A altura mínima dos textos dá à coluna do nó a mesma altura, para o troço da
                // linha chegar ao nó seguinte.
                // Para o TalkBack, o ponto é um só elemento lido com o texto do marcador, como a
                // `LinhaComDoisNos` (os textos ficam juntos no mesmo nó, mas lê-se a descrição).
                Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {
                    contentDescription = textoDoPonto(p)
                },
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Coluna do nó: o círculo numerado e, se não for o último, o troço até ao seguinte.
                Column(
                    Modifier.fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NoDoPonto(numeroDoPonto(p), ePartidaOuDestino(p), corEscura, corDaLinha)
                    if (!ultimo) Box(Modifier.width(3.dp).weight(1f).background(corDaLinha))
                }
                // O espaço por baixo do texto é o comprimento do troço entre dois nós.
                Column(Modifier.padding(bottom = if (ultimo) 0.dp else 18.dp)) {
                    Text(p.local, fontWeight = FontWeight.SemiBold)
                    Text(
                        nomeDoTipo(p),
                        color = CINZENTO_TEXTO,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

/**
 * Nó numerado da lista dos pontos, igual ao ícone do marcador (`iconeDoPonto`): círculo de 27 dp,
 * contorno de 3 dp na cor principal do tema (`corDoContorno`), fundo escuro (`corEscura`) e
 * número branco na partida e no destino (`extremo`), fundo branco e número escuro nos outros.
 * O número tem tamanho fixo (12 dp, não ampliado com o texto do sistema) para caber sempre no
 * círculo, como no marcador; o TalkBack lê o ponto inteiro.
 */
@Composable
private fun NoDoPonto(numero: Int, extremo: Boolean, corEscura: Color, corDoContorno: Color) {
    val tamanhoDoNumero = with(LocalDensity.current) { 12.dp.toSp() }
    Box(
        Modifier.size(27.dp)
            .background(if (extremo) corEscura else Color.White, CircleShape)
            .border(3.dp, corDoContorno, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            numero.toString(),
            color = if (extremo) Color.White else corEscura,
            fontSize = tamanhoDoNumero,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/**
 * Cor escura do percurso (marcadores e linha do mapa, preenchimento e números dos nós da lista), igual nos temas claro e escuro: com
 * a cor principal do tema escuro (clara), os números brancos ficavam com contraste de ~1,7:1.
 */
private val COR_DO_PERCURSO = Color(0xFF173C33)
