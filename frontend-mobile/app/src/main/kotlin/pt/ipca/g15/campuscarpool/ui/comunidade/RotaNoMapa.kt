package pt.ipca.g15.campuscarpool.ui.comunidade

import org.osmdroid.util.GeoPoint
import pt.ipca.g15.campuscarpool.data.remote.PontoDaRota
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.domain.NumerosPt

/*
 * Conversão da rota da API para o mapa (RF-F008-07), separada do ecrã para se poder testar.
 * Contrato da I112: `pontosOrdenados[]` = { ordem, tipo, local, latitude, longitude } (campos
 * planos) e `geometria` = lista de pares [latitude, longitude]; `geometriaAproximada` é true
 * quando a linha são só retas entre os pontos (reserva final, sem serviço de mapas).
 */

/**
 * Um marcador do mapa (desenho A, passo A2): a posição, o número do círculo (o mesmo da lista dos
 * pontos), o texto que aparece ao tocar e se é a partida ou o destino da viagem (`extremo`: nó
 * escuro) ou um ponto de um passageiro (nó branco com contorno escuro).
 */
data class MarcadorDoMapa(
    val posicao: GeoPoint,
    val numero: Int,
    val texto: String,
    val extremo: Boolean
)

/**
 * Marcadores do mapa, um por ponto com coordenadas válidas (os outros ficam só na lista). O texto
 * que aparece ao tocar é o mesmo que o TalkBack lê na lista, por exemplo «1. Braga (Partida)»
 * (RC23-17; antes só dizia «Ponto N»).
 */
fun marcadoresDoMapa(rota: RotaDaViagem): List<MarcadorDoMapa> =
    rota.pontosOrdenados.orEmpty().mapIndexedNotNull { indice, original ->
        // A resposta legada não incluía `ordem`; o Gson preenchia todos os pontos com 0.
        // A lista já vem ordenada pelo backend, por isso o índice mantém números únicos.
        val p = original.copy(ordem = indice)
        coordenada(p.latitude, p.longitude)?.let { posicao ->
            MarcadorDoMapa(posicao, numeroDoPonto(p), textoDoPonto(p), ePartidaOuDestino(p))
        }
    }

/** Linha do mapa: geometria da API ou, em respostas antigas, retas entre pontos coordenados. */
fun linhaDoMapa(rota: RotaDaViagem): List<GeoPoint> {
    val geometria = rota.geometria.orEmpty().mapNotNull { par ->
        // Um par com outro tamanho não é uma coordenada: ignora-se.
        if (par.size != 2) null else coordenada(par[0], par[1])
    }
    if (geometria.size >= 2) return geometria
    return rota.pontosOrdenados.orEmpty().mapNotNull { coordenada(it.latitude, it.longitude) }
}

/** Sem dois pontos válidos da geometria rodoviária, o mapa só pode desenhar uma aproximação. */
fun tracadoAproximado(rota: RotaDaViagem): Boolean = rota.geometriaAproximada ||
    rota.geometria.orEmpty().count { par ->
        par.size == 2 && coordenada(par[0], par[1]) != null
    } < 2

/** Nome de cada tipo de ponto da API para o utilizador (o mesmo do web). */
private val NOME_DO_TIPO = mapOf(
    "Origem" to "Partida",
    "Recolha" to "Recolha de passageiro",
    "DestinoPassageiro" to "Saída de passageiro",
    "Destino" to "Destino",
    "DestinoViagem" to "Destino"
)

/**
 * Número do ponto no círculo do mapa e no nó da lista (o mesmo nos dois, RC23-18). A `ordem` da
 * API começa em 0 e a numeração em 1.
 */
fun numeroDoPonto(p: PontoDaRota): Int = p.ordem + 1

/**
 * Nome do tipo do ponto para o utilizador («Partida», «Recolha de passageiro», «Saída de
 * passageiro», «Destino»); um tipo desconhecido aparece tal como vem da API. A lista mostra só o
 * tipo, sem dizer de quem é o ponto: a API não o devolve (desenho A, decisão 2).
 */
fun nomeDoTipo(p: PontoDaRota): String = NOME_DO_TIPO[p.tipo] ?: p.tipo

/**
 * Verdadeiro para a partida e o destino da viagem, que têm o nó escuro (no mapa e na lista);
 * falso para os pontos dos passageiros (recolhas e saídas), com o nó branco (desenho A, 8b).
 */
fun ePartidaOuDestino(p: PontoDaRota): Boolean =
    p.tipo == "Origem" || p.tipo == "Destino" || p.tipo == "DestinoViagem"

/**
 * Texto de um ponto, por exemplo «1. Braga (Partida)»: o que aparece ao tocar no marcador e o que
 * o TalkBack lê em cada ponto da lista (`LinhaDosPontos`).
 */
fun textoDoPonto(p: PontoDaRota): String = "${numeroDoPonto(p)}. ${p.local} (${nomeDoTipo(p)})"

/** Texto por baixo do mapa: diz se a linha é o traçado rodoviário ou só retas aproximadas. */
fun legendaDaRota(rota: RotaDaViagem): String {
    val tracado = if (tracadoAproximado(rota)) {
        "Traçado aproximado (linha reta entre os pontos)."
    } else {
        "Traçado rodoviário da rota."
    }
    return "$tracado © OpenStreetMap contributors. Sem rede, consulta a lista de pontos."
}

/**
 * Resumo de uma rota (RF-F008-10): «21,5 km · 25 min» e, se a API o trouxer, o custo indicativo
 * por participante em euros escritos como em Portugal («3,50 €», RC23-06) com a nota de RF-F008-11
 * (RC23-07). Usa-se na pré-visualização de «Ver nova rota» do condutor (I079).
 */
fun resumoDaRota(rota: RotaDaViagem): String {
    val distancia = textoDaDistancia(rota.distanciaTotalKm, rota.duracaoTotalMinutos)
    val custo = rota.estimativaCusto ?: return distancia
    val valor = NumerosPt.dinheiro(custo.custoPorParticipante, custo.moeda)
    return "$distancia. Custo indicativo: $valor por participante. $NOTA_CUSTO"
}

/** Devolve o ponto só se a latitude e a longitude existirem e estiverem dentro dos limites. */
private fun coordenada(latitude: Double?, longitude: Double?): GeoPoint? {
    if (latitude == null || longitude == null) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return GeoPoint(latitude, longitude)
}
