package pt.ipca.g15.campuscarpool

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.ipca.g15.campuscarpool.data.remote.AvisoDaViagem
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.PaginaConversas
import pt.ipca.g15.campuscarpool.data.remote.PaginaHistorico
import pt.ipca.g15.campuscarpool.data.remote.PaginaNotificacoes
import pt.ipca.g15.campuscarpool.data.remote.PaginaPesquisa
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.Simulacao
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem

/**
 * Leitura das respostas S08 e S09 com os nomes da API v06 (contrato da I112): cada
 * JSON tem os campos que o backend envia (os DTO de `backend/src`) e o teste confirma que as
 * classes de `ModelosComunidade.kt` os leem todos. Um nome errado dava null em silêncio.
 */
class ModelosComunidadeTest {
    private val gson = Gson()

    private inline fun <reified T> ler(json: String): T = gson.fromJson(json, T::class.java)

    @Test fun detalheTrazCondutorEEstimativa() {
        val v = ler<DetalhesViagem>(
            "{\"id\":\"V1\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2," +
                "\"estado\":\"Ativa\",\"distanciaKm\":21.5,\"duracaoMinutos\":25," +
                "\"condutorId\":\"C\",\"condutor\":{\"id\":\"C\",\"nome\":\"Carla\"," +
                "\"classificacaoMedia\":4.5},\"pontosAdicionais\":1,\"estimativaCusto\":{" +
                "\"distanciaKm\":21.5,\"precoPorKm\":0.2,\"passageirosAceites\":1," +
                "\"totalParticipantes\":2,\"custoTotalEstimado\":4.3," +
                "\"custoPorParticipante\":2.15,\"indicativo\":true,\"moeda\":\"EUR\"}," +
                "\"estimativaIndisponivelMotivo\":null,\"lugaresOferecidos\":3," +
                "\"minhaParticipacao\":{\"id\":\"P1\",\"estado\":\"Aceite\"}}"
        )
        assertEquals(
            listOf("V1", "Barcelos", "Braga", "Ativa"),
            listOf(v.id, v.origem, v.destino, v.estado)
        )
        assertEquals("2099-12-01T09:30:00Z", v.partidaEm)
        assertEquals(2, v.lugaresDisponiveis)
        assertEquals(21.5, v.distanciaKm!!, 0.001)
        assertEquals(25, v.duracaoMinutos)
        assertEquals("C", v.condutorId)
        assertEquals("C", v.condutor!!.id)
        assertEquals("Carla", v.condutor!!.nome)
        assertEquals(4.5, v.condutor!!.classificacaoMedia!!, 0.001)
        val custo = v.estimativaCusto!!
        assertEquals(4.3, custo.custoTotalEstimado, 0.001)
        assertEquals(2.15, custo.custoPorParticipante, 0.001)
        assertEquals("EUR", custo.moeda)
        assertNull(v.estimativaIndisponivelMotivo)
        assertEquals(3, v.lugaresOferecidos)
        assertEquals("P1", v.minhaParticipacao!!.id)
        assertEquals("Aceite", v.minhaParticipacao!!.estado)
    }

    @Test fun detalheSemPedidoDoProprioTrazMinhaParticipacaoNula() {
        val v = ler<DetalhesViagem>(
            "{\"id\":\"V1\",\"lugaresOferecidos\":3,\"minhaParticipacao\":null}"
        )
        assertNull(v.minhaParticipacao)
    }

    @Test fun pesquisaTrazOEnvelopeEAsViagens() {
        val p = ler<PaginaPesquisa>(
            "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{\"id\":\"V1\"," +
                "\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":3," +
                "\"distanciaKm\":null,\"duracaoMinutos\":null,\"pontosAdicionais\":0," +
                "\"condutor\":null}]}"
        )
        assertEquals(listOf(1, 1, 20), listOf(p.total, p.pagina, p.tamanho))
        val v = p.viagens!!.single()
        assertEquals(listOf("V1", "Barcelos", "Braga"), listOf(v.id, v.origem, v.destino))
        assertEquals("2099-12-01T09:30:00Z", v.partidaEm)
        assertEquals(3, v.lugaresDisponiveis)
        assertNull(v.condutor)
    }

    @Test fun simulacaoDoCondutorTrazOrdemERotaSimulada() {
        val s = ler<Simulacao>(
            "{\"viagemId\":\"V1\",\"pedidoId\":\"R1\",\"distanciaOriginalKm\":20.0," +
                "\"duracaoOriginalMinutos\":20,\"distanciaSimuladaKm\":22.5," +
                "\"duracaoSimuladaMinutos\":24,\"desvioDistanciaKm\":2.5," +
                "\"desvioDuracaoMinutos\":4,\"ordemOriginal\":[\"A\",\"B\"]," +
                "\"ordemSimulada\":[\"A\",\"X\",\"B\"],\"rotaSimulada\":{\"pontosOrdenados\":[" +
                "{\"ordem\":1,\"tipo\":\"Origem\",\"local\":\"A\",\"latitude\":41.5," +
                "\"longitude\":-8.6}],\"distanciaTotalKm\":22.5,\"duracaoTotalMinutos\":24," +
                "\"geometria\":[[41.5,-8.6]],\"geometriaAproximada\":true}}"
        )
        assertEquals(20.0, s.distanciaOriginalKm, 0.001)
        assertEquals(20, s.duracaoOriginalMinutos)
        assertEquals(22.5, s.distanciaSimuladaKm, 0.001)
        assertEquals(24, s.duracaoSimuladaMinutos)
        assertEquals(2.5, s.desvioDistanciaKm, 0.001)
        assertEquals(4, s.desvioDuracaoMinutos)
        assertEquals(listOf("A", "B"), s.ordemOriginal)
        assertEquals(listOf("A", "X", "B"), s.ordemSimulada)
        val rota = s.rotaSimulada!!
        val ponto = rota.pontosOrdenados!!.single()
        assertEquals(listOf(1, "Origem", "A"), listOf(ponto.ordem, ponto.tipo, ponto.local))
        assertEquals(-8.6, ponto.longitude!!, 0.001)
        assertEquals(22.5, rota.distanciaTotalKm!!, 0.001)
        assertEquals(24, rota.duracaoTotalMinutos)
        assertTrue(rota.geometriaAproximada)
    }

    @Test fun passageiroAceiteSemIdParaQuemNaoEOCondutor() {
        val p = ler<PassageiroDaViagem>(
            "{\"id\":null,\"passageiroId\":\"P\",\"nome\":\"Paulo\",\"recolha\":\"Rua A\"," +
                "\"destino\":null}"
        )
        assertNull(p.id)
        assertEquals(listOf("P", "Paulo", "Rua A"), listOf(p.passageiroId, p.nome, p.recolha))
        assertNull(p.destino)
    }

    @Test fun conversasEMensagensTrazemOsCamposDaI112() {
        val c = ler<PaginaConversas>(
            "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"conversas\":[{" +
                "\"outroUtilizadorId\":\"B\",\"outroUtilizadorNome\":\"Rui\"," +
                "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"Olá\"," +
                "\"ultimaMensagemEm\":\"2026-11-20T10:00:00Z\"}]}"
        )
        assertEquals(listOf(1, 1, 20), listOf(c.total, c.pagina, c.tamanho))
        val r = c.conversas!!.single()
        assertEquals(
            listOf("B", "Rui", "M1", "Olá", "2026-11-20T10:00:00Z"),
            listOf(
                r.outroUtilizadorId,
                r.outroUtilizadorNome,
                r.ultimaMensagemId,
                r.ultimaMensagem,
                r.ultimaMensagemEm
            )
        )
        val m = ler<MensagemIndividual>(
            "{\"id\":\"M1\",\"remetenteId\":\"A\",\"destinatarioId\":\"B\"," +
                "\"conteudo\":\"Olá\",\"enviadoEm\":\"2026-11-20T10:00:00Z\"}"
        )
        assertEquals(
            listOf("M1", "A", "B", "Olá", "2026-11-20T10:00:00Z"),
            listOf(m.id, m.remetenteId, m.destinatarioId, m.conteudo, m.enviadoEm)
        )
        val a = ler<AvisoDaViagem>(
            "{\"id\":\"A1\",\"viagemId\":\"V1\",\"condutorId\":\"C\",\"conteudo\":\"Atraso\"," +
                "\"criadoEm\":\"2026-11-20T10:00:00Z\"}"
        )
        assertEquals(
            listOf("A1", "Atraso", "2026-11-20T10:00:00Z"),
            listOf(a.id, a.conteudo, a.criadoEm)
        )
    }

    @Test fun notificacoesTrazemRemetenteEViagem() {
        val p = ler<PaginaNotificacoes>(
            "{\"itens\":[{\"id\":\"N1\",\"utilizadorId\":\"U\",\"viagemId\":\"V1\"," +
                "\"remetenteId\":\"B\",\"tipo\":\"NovaMensagem\",\"titulo\":\"Mensagem\"," +
                "\"conteudo\":\"Olá\",\"lidaEm\":null,\"criadaEm\":\"2026-11-20T10:00:00Z\"}]," +
                "\"pagina\":1,\"tamanhoPagina\":20,\"total\":1,\"totalPaginas\":1,\"naoLidas\":1}"
        )
        assertEquals(listOf(1, 1, 1), listOf(p.pagina, p.totalPaginas, p.naoLidas))
        val n = p.itens!!.single()
        assertEquals(
            listOf("N1", "V1", "B", "NovaMensagem", "Mensagem", "Olá", "2026-11-20T10:00:00Z"),
            listOf(n.id, n.viagemId, n.remetenteId, n.tipo, n.titulo, n.conteudo, n.criadaEm)
        )
        assertNull(n.lidaEm)
    }

    @Test fun historicoTrazTotaisESeisListas() {
        val h = ler<PaginaHistorico>(
            "{\"pagina\":1,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":1," +
                "\"viagensComoPassageiro\":2,\"pedidosEfetuados\":3,\"pedidosRecebidos\":4," +
                "\"notificacoes\":5,\"avisos\":6}," +
                "\"viagensComoCondutor\":[{\"id\":\"V1\",\"origem\":\"A\",\"destino\":\"B\"," +
                "\"partidaEm\":\"2026-11-20T10:00:00Z\",\"estado\":\"Concluida\"," +
                "\"lugaresOferecidos\":3,\"participacaoId\":null,\"estadoParticipacao\":null}]," +
                "\"viagensComoPassageiro\":[],\"pedidosEfetuados\":[{\"id\":\"R1\"," +
                "\"viagemId\":\"V1\",\"origem\":\"A\",\"destino\":\"B\"," +
                "\"partidaEm\":\"2026-11-20T10:00:00Z\",\"criadoEm\":\"2026-11-19T10:00:00Z\"," +
                "\"estado\":\"Aceite\",\"pontoRecolha\":\"Rua A\",\"pontoDestino\":null}]," +
                "\"pedidosRecebidos\":[],\"notificacoes\":[{\"id\":\"N1\",\"viagemId\":null," +
                "\"remetenteId\":null,\"tipo\":\"Aviso\",\"titulo\":\"T\",\"conteudo\":\"C\"," +
                "\"criadaEm\":\"2026-11-20T10:00:00Z\"}],\"avisos\":[{\"id\":\"A1\"," +
                "\"viagemId\":\"V1\",\"conteudo\":\"Atraso\",\"criadoEm\":\"2026-11-20T10:00:00Z\"}]}"
        )
        assertEquals(1, h.pagina)
        assertEquals(20, h.tamanho)
        val t = h.totais
        assertEquals(
            listOf(1, 2, 3, 4, 5, 6),
            listOf(
                t.viagensComoCondutor,
                t.viagensComoPassageiro,
                t.pedidosEfetuados,
                t.pedidosRecebidos,
                t.notificacoes,
                t.avisos
            )
        )
        val v = h.viagensComoCondutor!!.single()
        assertEquals(
            listOf("V1", "A", "B", "2026-11-20T10:00:00Z", "Concluida"),
            listOf(v.id, v.origem, v.destino, v.partidaEm, v.estado)
        )
        assertTrue(h.viagensComoPassageiro!!.isEmpty())
        assertTrue(h.pedidosRecebidos!!.isEmpty())
        val p = h.pedidosEfetuados!!.single()
        assertEquals(
            listOf("R1", "V1", "A", "B", "2026-11-20T10:00:00Z", "Aceite", "Rua A"),
            listOf(p.id, p.viagemId, p.origem, p.destino, p.partidaEm, p.estado, p.pontoRecolha)
        )
        assertNull(p.pontoDestino)
        val n = h.notificacoes!!.single()
        assertEquals(
            listOf("N1", "T", "C", "2026-11-20T10:00:00Z"),
            listOf(n.id, n.titulo, n.conteudo, n.criadaEm)
        )
        val a = h.avisos!!.single()
        assertEquals(
            listOf("A1", "V1", "Atraso", "2026-11-20T10:00:00Z"),
            listOf(a.id, a.viagemId, a.conteudo, a.criadoEm)
        )
        assertFalse(h.avisos!!.isEmpty())
    }
}
