package pt.ipca.g15.campuscarpool

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pt.ipca.g15.campuscarpool.data.remote.BilheteHub
import pt.ipca.g15.campuscarpool.data.remote.HubTempoReal
import pt.ipca.g15.campuscarpool.data.remote.LigacaoHub
import pt.ipca.g15.campuscarpool.data.remote.enderecoDoHub
import pt.ipca.g15.campuscarpool.domain.model.Resultado

/** Hub com bilhete (contrato da I112), com uma ligação falsa em vez do SignalR. */
@OptIn(ExperimentalCoroutinesApi::class)
class HubTempoRealTest {
    /** Ligação falsa: `aberta` diz se está ligada; `paradas` conta os fechos. */
    private class LigacaoFalsa(val endereco: String) : LigacaoHub {
        var aberta = false
        var paradas = 0
        override fun iniciar() {
            aberta = true
        }
        override fun ligada() = aberta
        override fun parar() {
            aberta = false
            paradas++
        }
    }

    private val ligacoes = mutableListOf<LigacaoFalsa>()
    private var bilhetes = 0
    private var sessao = true
    private var bilheteFalha = false

    private fun TestScope.hub() = HubTempoReal(
        raizApi = "https://servidor.test/api/v1/",
        pedirBilhete = {
            if (bilheteFalha) {
                Resultado.Falha("A sessão não é válida.", 401)
            } else {
                bilhetes++
                Resultado.Sucesso(BilheteHub("b$bilhetes", "2099-01-01T00:00:30Z"))
            }
        },
        temSessao = { sessao },
        abrir = { endereco, _ -> LigacaoFalsa(endereco).also { ligacoes += it } },
        intervaloMs = 1_000,
        io = StandardTestDispatcher(testScheduler)
    )

    @Test fun enderecoUsaOBilheteNaRaizDoServidor() = assertEquals(
        "https://servidor.test/hubs/pedidos?bilhete=a%2Bb",
        enderecoDoHub("https://servidor.test/api/v1/", "a+b")
    )

    @Test fun ligarPedeBilheteEUsaAQuery() = runTest {
        val eventos = mutableListOf<Unit>()
        val tarefa = launch { hub().manterLigado { eventos += Unit } }
        runCurrent()
        assertEquals(1, bilhetes)
        assertEquals("https://servidor.test/hubs/pedidos?bilhete=b1", ligacoes.single().endereco)
        assertFalse(ligacoes.single().endereco.contains("access_token"))
        // Logo depois de ligar, os ecrãs recarregam.
        assertEquals(1, eventos.size)
        tarefa.cancel()
    }

    @Test fun religarPedeUmBilheteNovo() = runTest {
        val tarefa = launch { hub().manterLigado {} }
        runCurrent()
        ligacoes.single().aberta = false
        advanceTimeBy(1_001)
        assertEquals(2, bilhetes)
        assertEquals("https://servidor.test/hubs/pedidos?bilhete=b2", ligacoes.last().endereco)
        tarefa.cancel()
    }

    @Test fun semSessaoDeixaDeLigarEFechaALigacao() = runTest {
        val tarefa = launch { hub().manterLigado {} }
        runCurrent()
        sessao = false
        advanceTimeBy(1_001)
        assertTrue(tarefa.isCompleted)
        assertEquals(1, ligacoes.single().paradas)
        assertEquals(1, bilhetes)
    }

    @Test fun bilheteRecusadoNaoAbreLigacao() = runTest {
        bilheteFalha = true
        val tarefa = launch { hub().manterLigado {} }
        runCurrent()
        assertTrue(ligacoes.isEmpty())
        tarefa.cancel()
    }

    /**
     * M1 (revisão da E3): `manterLigado` corre no fio principal (`LaunchedEffect`). Quando a
     * ligação cai, fechá-la pode bloquear (sem rede, o `stop()` do SignalR fica à espera); o fecho
     * tem de correr no despachante `io` e deixar o fio principal livre. Usa fios reais: um faz de
     * fio principal, outro de `io`; a ligação falsa está sempre caída e o `parar()` bloqueia.
     */
    @Test fun fecharUmaLigacaoCaidaNaoPrendeOFioPrincipal() {
        val fioPrincipal = Executors.newSingleThreadExecutor()
        val principal = fioPrincipal.asCoroutineDispatcher()
        val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val pararComecou = CountDownLatch(1)
        val libertar = CountDownLatch(1)
        val bloqueante = object : LigacaoHub {
            override fun iniciar() = Unit
            override fun ligada() = false
            override fun parar() {
                pararComecou.countDown()
                libertar.await()
            }
        }
        val hub = HubTempoReal(
            raizApi = "https://servidor.test/api/v1/",
            pedirBilhete = { Resultado.Sucesso(BilheteHub("b", "2099-01-01T00:00:30Z")) },
            temSessao = { true },
            abrir = { _, _ -> bloqueante },
            intervaloMs = 1,
            io = io
        )
        try {
            runBlocking {
                val tarefa = launch(principal) { hub.manterLigado {} }
                val pararChamado = pararComecou.await(5, SECONDS)
                // Com o parar() bloqueado, uma tarefa posta no fio principal ainda corre.
                val respondeu = CountDownLatch(1)
                fioPrincipal.execute { respondeu.countDown() }
                val livre = respondeu.await(2, SECONDS)
                // Liberta o parar() antes de verificar, para o teste acabar mesmo a falhar.
                libertar.countDown()
                tarefa.cancelAndJoin()
                assertTrue("O parar() não chegou a ser chamado.", pararChamado)
                assertTrue("O fio principal ficou preso no parar().", livre)
            }
        } finally {
            libertar.countDown()
            principal.close()
            io.close()
        }
    }

    @Test fun cancelarFechaALigacao() = runTest {
        val tarefa = launch { hub().manterLigado {} }
        runCurrent()
        tarefa.cancel()
        runCurrent()
        assertEquals(1, ligacoes.single().paradas)
    }
}
