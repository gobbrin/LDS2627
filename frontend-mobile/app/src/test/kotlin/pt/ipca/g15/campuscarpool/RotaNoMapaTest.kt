package pt.ipca.g15.campuscarpool

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.PontoDaRota
import pt.ipca.g15.campuscarpool.data.remote.RotaDaViagem
import pt.ipca.g15.campuscarpool.ui.comunidade.ePartidaOuDestino
import pt.ipca.g15.campuscarpool.ui.comunidade.legendaDaRota
import pt.ipca.g15.campuscarpool.ui.comunidade.linhaDoMapa
import pt.ipca.g15.campuscarpool.ui.comunidade.marcadoresDoMapa
import pt.ipca.g15.campuscarpool.ui.comunidade.nomeDoTipo
import pt.ipca.g15.campuscarpool.ui.comunidade.numeroDoPonto
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDoPonto
import pt.ipca.g15.campuscarpool.ui.comunidade.tracadoAproximado

/** Conversão da rota da API (contrato I112: pontos planos e geometria) para o mapa. */
@RunWith(RobolectricTestRunner::class)
class RotaNoMapaTest {
    private val rota = daApi<RotaDaViagem>(
        "{\"pontosOrdenados\":[" +
            "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
            "\"latitude\":41.53,\"longitude\":-8.61}," +
            "{\"ordem\":1,\"tipo\":\"Destino\",\"local\":\"Braga\"," +
            "\"latitude\":41.55,\"longitude\":-8.42}]," +
            "\"geometria\":[[41.53,-8.61],[41.54,-8.50],[41.55,-8.42]]," +
            "\"geometriaAproximada\":false}"
    )

    @Test fun textoDoPontoNumeraAPartirDeUmEComONomeDoTipo() {
        // A API numera a partir de 0 e manda o tipo em bruto; o web mostra 1 e o nome.
        assertEquals(
            "1. Braga (Partida)",
            textoDoPonto(PontoDaRota(0, "Origem", "Braga", null, null))
        )
        assertEquals(
            "2. Famalicão (Saída de passageiro)",
            textoDoPonto(PontoDaRota(1, "DestinoPassageiro", "Famalicão", null, null))
        )
        assertEquals("3. Porto (Outro)", textoDoPonto(PontoDaRota(2, "Outro", "Porto", null, null)))
    }

    /** RC23-17: cada marcador tem a posição (campos planos) e o texto da lista ao tocar. */
    @Test fun marcadoresLeemLatitudeELongitudePlanasEDizemOPonto() {
        val marcadores = marcadoresDoMapa(rota)
        assertEquals(2, marcadores.size)
        assertEquals(41.53, marcadores[0].posicao.latitude, 0.0001)
        assertEquals(-8.42, marcadores[1].posicao.longitude, 0.0001)
        assertEquals(textoDoPonto(rota.pontosOrdenados!![0]), marcadores[0].texto)
    }

    /**
     * Desenho A (A2): o número do marcador é o do nó da lista (ordem da API + 1) e só a partida e
     * o destino da viagem têm o nó escuro; recolhas e saídas de passageiros têm o nó branco.
     */
    @Test fun marcadoresTemONumeroDaListaEACorDoTipo() {
        val comRecolha = daApi<RotaDaViagem>(
            "{\"pontosOrdenados\":[" +
                "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
                "\"latitude\":41.53,\"longitude\":-8.61}," +
                "{\"ordem\":1,\"tipo\":\"Recolha\",\"local\":\"Rua A\"," +
                "\"latitude\":41.54,\"longitude\":-8.50}," +
                "{\"ordem\":2,\"tipo\":\"DestinoPassageiro\",\"local\":\"Rua B\"," +
                "\"latitude\":41.545,\"longitude\":-8.45}," +
                "{\"ordem\":3,\"tipo\":\"DestinoViagem\",\"local\":\"Braga\"," +
                "\"latitude\":41.55,\"longitude\":-8.42}]," +
                "\"geometriaAproximada\":false}"
        )
        val marcadores = marcadoresDoMapa(comRecolha)
        assertEquals(listOf(1, 2, 3, 4), marcadores.map { it.numero })
        assertEquals(listOf(true, false, false, true), marcadores.map { it.extremo })
        assertEquals("2. Rua A (Recolha de passageiro)", marcadores[1].texto)
    }

    @Test fun numeroTipoEExtremoDeCadaPonto() {
        val partida = PontoDaRota(0, "Origem", "Barcelos", null, null)
        val recolha = PontoDaRota(1, "Recolha", "Rua A", null, null)
        val destino = PontoDaRota(2, "DestinoViagem", "Braga", null, null)
        assertEquals(1, numeroDoPonto(partida))
        assertEquals(3, numeroDoPonto(destino))
        assertEquals("Partida", nomeDoTipo(partida))
        assertEquals("Recolha de passageiro", nomeDoTipo(recolha))
        assertEquals("Destino", nomeDoTipo(destino))
        // Um tipo que a app ainda não conhece aparece tal como vem.
        assertEquals("Outro", nomeDoTipo(PontoDaRota(3, "Outro", "X", null, null)))
        assertTrue(ePartidaOuDestino(partida))
        assertTrue(ePartidaOuDestino(destino))
        assertFalse(ePartidaOuDestino(recolha))
        assertFalse(ePartidaOuDestino(PontoDaRota(1, "DestinoPassageiro", "Rua B", null, null)))
    }

    @Test fun linhaLeOsParesDaGeometria() {
        val linha = linhaDoMapa(rota)
        assertEquals(3, linha.size)
        assertEquals(-8.50, linha[1].longitude, 0.0001)
    }

    @Test fun coordenadasForaDosLimitesOuEmFaltaSaoIgnoradas() {
        val estranha = daApi<RotaDaViagem>(
            "{\"pontosOrdenados\":[" +
                "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Inválido\"," +
                "\"latitude\":91,\"longitude\":0}," +
                "{\"ordem\":1,\"tipo\":\"DestinoViagem\",\"local\":\"X\"}]," +
                "\"geometria\":[[41.5],[41.5,-8.5]]}"
        )
        assertTrue(marcadoresDoMapa(estranha).isEmpty())
        assertEquals(0, linhaDoMapa(estranha).size)
    }

    @Test fun semGeometriaUsaRetaEntrePontosEDizQueEAproximada() {
        val semGeometria = daApi<RotaDaViagem>(
            "{\"pontosOrdenados\":[" +
                "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Porto\"," +
                "\"latitude\":41.15,\"longitude\":-8.61}," +
                "{\"ordem\":1,\"tipo\":\"DestinoViagem\",\"local\":\"Felgueiras\"," +
                "\"latitude\":41.37,\"longitude\":-8.20}]}"
        )
        val linha = linhaDoMapa(semGeometria)
        assertEquals(2, linha.size)
        assertTrue(tracadoAproximado(semGeometria))
        assertTrue(legendaDaRota(semGeometria).startsWith("Traçado aproximado"))
    }

    @Test fun semGeometriaNemPontosNaoDesenhaLinha() = assertTrue(
        linhaDoMapa(daApi<RotaDaViagem>("{}")).isEmpty()
    )

    @Test fun marcadoresCorrigemOrdensDuplicadasDaRespostaLegada() {
        val repetidos = daApi<RotaDaViagem>(
            "{\"pontosOrdenados\":[" +
                "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Porto\"," +
                "\"latitude\":41.15,\"longitude\":-8.61}," +
                "{\"ordem\":0,\"tipo\":\"DestinoViagem\",\"local\":\"Felgueiras\"," +
                "\"latitude\":41.37,\"longitude\":-8.20}]}"
        )
        assertEquals(listOf(1, 2), marcadoresDoMapa(repetidos).map { it.numero })
    }

    @Test fun legendaDizSeOTracadoEAproximado() {
        assertTrue(legendaDaRota(rota).startsWith("Traçado rodoviário"))
        val aproximada = daApi<RotaDaViagem>("{\"geometriaAproximada\":true}")
        assertTrue(legendaDaRota(aproximada).startsWith("Traçado aproximado"))
    }
}
