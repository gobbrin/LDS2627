package pt.ipca.g15.campuscarpool

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pt.ipca.g15.campuscarpool.domain.model.CamposViagem
import pt.ipca.g15.campuscarpool.domain.model.LocaisDaViagem

/**
 * I079: rota guardada e «Ver nova rota» (`simular-alteracao`) no ecrã de gestão da viagem.
 * Regras do contrato da I112: os mapas só se chamam a pedido; sem mapas, a hora e os
 * lugares continuam alteráveis; nada se grava na simulação.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GestaoRotaViewModelTest {
    private val despachante = UnconfinedTestDispatcher()

    // Valores lidos do servidor (detalhesViagemDeTeste), em hora de Portugal.
    private val guardados = CamposViagem("Barcelos", "Braga", "01/12/2099", "09:30", "3")

    @Before fun preparar() = Dispatchers.setMain(despachante)

    @After fun limpar() = Dispatchers.resetMain()

    /** Abre a gestão da viagem de teste com a API preparada pelo teste. */
    private fun TestScope.aGerir(preparar: ApiDeTeste.() -> Unit = {}) =
        Cenario(backgroundScope, preparar = preparar).also {
            it.gerirViagem.abrir(ID_VIAGEM)
            runCurrent()
        }

    @Test fun abrirLeARotaGuardadaSemSimular() = runTest(despachante) {
        val c = aGerir()
        val estado = c.gerirViagem.estado.value
        assertNotNull(estado.rota)
        assertNull(estado.erroRota)
        assertEquals(1, c.api.pedidosRota)
        // Abrir o ecrã não chama os mapas.
        assertEquals(0, c.api.pedidosSimularAlteracao)
    }

    @Test fun semMapasARotaFaltaMasAHoraAindaSeAltera() = runTest(despachante) {
        val c = aGerir { rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.") }
        assertEquals("Serviço de mapas indisponível.", c.gerirViagem.estado.value.erroRota)
        assertTrue(c.gerirViagem.estado.value.alteravel(java.time.Instant.EPOCH))
        c.gerirViagem.alterar(ID_VIAGEM, guardados.copy(hora = "10:15"))
        runCurrent()
        assertEquals(1, c.api.pedidosAlterarViagem)
        // Os locais vão com o texto guardado: o backend não recalcula a rota.
        assertEquals("Barcelos", c.api.dadosViagemEnviados!!.origem)
        assertEquals("Braga", c.api.dadosViagemEnviados!!.destino)
        assertEquals(0, c.api.pedidosSimularAlteracao)
    }

    @Test fun verNovaRotaEnviaOsLocaisSemEspacosENaoGrava() = runTest(despachante) {
        val c = aGerir()
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "  Braga, Gualtar "))
        runCurrent()
        assertEquals(LocaisDaViagem("Barcelos", "Braga, Gualtar"), c.api.locaisSimulados)
        val estado = c.gerirViagem.estado.value
        assertEquals(30.0, estado.rotaSimulada!!.distanciaTotalKm!!, 0.001)
        assertNull(estado.erroSimulacao)
        assertEquals(0, c.api.pedidosAlterarViagem)
    }

    @Test fun semOrigemOuDestinoNaoChamaAApi() = runTest(despachante) {
        val c = aGerir()
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(origem = "  "))
        runCurrent()
        assertEquals(0, c.api.pedidosSimularAlteracao)
        assertEquals(
            "Indica a origem e o destino para ver a nova rota.",
            c.gerirViagem.estado.value.erroSimulacao
        )
    }

    @Test fun conflitoNaSimulacaoMostraAMensagemDaApi() = runTest(despachante) {
        val c = aGerir {
            simularAlteracaoResposta =
                erroDaApi(409, "A viagem já partiu ou já não está ativa: não pode ser alterada.")
        }
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        val estado = c.gerirViagem.estado.value
        assertEquals(
            "A viagem já partiu ou já não está ativa: não pode ser alterada.",
            estado.erroSimulacao
        )
        assertNull(estado.rotaSimulada)
        assertTrue(!estado.aSimular)
        // A viagem continua no ecrã (a simulação não volta a ler nada).
        assertNotNull(estado.viagem)
        assertEquals(1, c.api.pedidosViagem)
    }

    @Test fun falhaDosMapasNaSimulacaoNaoImpedeGuardarALotacao() = runTest(despachante) {
        val c = aGerir { simularAlteracaoResposta = erroDaApi(502, "Serviço de mapas falhou.") }
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        assertEquals("Serviço de mapas falhou.", c.gerirViagem.estado.value.erroSimulacao)
        c.gerirViagem.alterar(ID_VIAGEM, guardados.copy(lugares = "4"))
        runCurrent()
        assertEquals(1, c.api.pedidosAlterarViagem)
        assertEquals(4, c.api.dadosViagemEnviados!!.lugares)
    }

    @Test fun mudarOsLocaisOuGuardarApagaAPreVisualizacao() = runTest(despachante) {
        val c = aGerir()
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        c.gerirViagem.limparSimulacao()
        assertNull(c.gerirViagem.estado.value.rotaSimulada)
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        c.gerirViagem.alterar(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        // Depois de guardar, a viagem e a rota guardada voltam a ser lidas.
        assertNull(c.gerirViagem.estado.value.rotaSimulada)
        assertEquals(2, c.api.pedidosRota)
    }

    @Test fun mudarOsLocaisDuranteOCalculoDescartaARespostaAntiga() = runTest(despachante) {
        // A rota que chega depois de mudar a origem seria a dos locais antigos.
        val espera = CompletableDeferred<Unit>()
        val c = aGerir { esperaSimular = espera }
        c.gerirViagem.simular(ID_VIAGEM, guardados.copy(destino = "Porto"))
        runCurrent()
        assertTrue(c.gerirViagem.estado.value.aSimular)
        c.gerirViagem.limparSimulacao()
        espera.complete(Unit)
        runCurrent()
        val estado = c.gerirViagem.estado.value
        assertNull(estado.rotaSimulada)
        assertFalse(estado.aSimular)
    }
}
