package pt.ipca.g15.campuscarpool

import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.PaginaPesquisa
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.ResumoAvaliacoes
import pt.ipca.g15.campuscarpool.data.remote.ViagemEmComum
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfilVm
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversasVm
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemVm
import pt.ipca.g15.campuscarpool.ui.comunidade.EstadoAvaliacaoPerfil
import pt.ipca.g15.campuscarpool.ui.comunidade.GestaoPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoVm
import pt.ipca.g15.campuscarpool.ui.comunidade.MeusPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PedidoPassageiroVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.chaveDoVm
import retrofit2.Response

/** ViewModels S08 com a API falsa: o que se pede à API e o que fica no estado (contrato I112). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ComunidadeViewModelsTest {
    private val despachante = UnconfinedTestDispatcher()
    private val api = ComunidadeApiFalsa()

    @Before fun preparar() = Dispatchers.setMain(despachante)

    @After fun limpar() = Dispatchers.resetMain()

    /** Gestão dos pedidos do condutor `C`, já com a viagem carregada. */
    private fun gestao(): GestaoPedidosVm {
        val vm = GestaoPedidosVm(api) { CONDUTOR }
        vm.carregar(ID_VIAGEM)
        return vm
    }

    /** Pedido do passageiro `P` (não lê nada ao ser criado). */
    private fun pedidoPassageiro() = PedidoPassageiroVm(api) { PASSAGEIRO }

    /** Um pedido pendente do passageiro na lista do histórico (os testes de paginação). */
    private val pedidoPendente =
        "{\"id\":\"R1\",\"viagemId\":\"V1\",\"origem\":\"Barcelos\"," +
            "\"destino\":\"Braga\",\"partidaEm\":\"2099-12-01T09:30:00Z\"," +
            "\"estado\":\"Pendente\"}"

    @Test fun condutorLePendentesEPassageiros() = runTest(despachante) {
        gestao()
        runCurrent()
        assertEquals(
            listOf("GET viagens/$ID_VIAGEM/pedidos", "GET viagens/$ID_VIAGEM/passageiros"),
            api.pedidos
        )
    }

    @Test fun pedidoSemPontosMostraErroLocalSemChamarAApi() = runTest(despachante) {
        val vm = pedidoPassageiro()
        vm.enviar(ID_VIAGEM, " ", "") {}
        runCurrent()
        assertEquals(PedidoPassageiroVm.SEM_PONTOS, vm.erro)
        assertFalse("POST pedidos" in api.pedidos)
    }

    @Test fun pedidoComRecolhaEnviaSoViagemIdERecolha() = runTest(despachante) {
        val vm = pedidoPassageiro()
        var depois = false
        vm.enviar(ID_VIAGEM, " Rua A ", "") { depois = true }
        runCurrent()
        val corpo = api.corpos.single()
        assertEquals(setOf("viagemId", "recolha"), corpo.keySet())
        assertEquals("Rua A", corpo.get("recolha").asString)
        assertEquals(ID_VIAGEM, corpo.get("viagemId").asString)
        assertTrue(depois)
    }

    /** RF-F004-01: pedir boleia só cria o pedido (fica pendente); aceitar é decisão do condutor. */
    @Test fun pedirBoleiaSoFazOPostDoPedidoENaoAceita() = runTest(despachante) {
        val vm = pedidoPassageiro()
        vm.enviar(ID_VIAGEM, "Rua A", "") {}
        runCurrent()
        assertEquals(listOf("POST pedidos"), api.pedidos)
        assertFalse(api.pedidos.any { it.startsWith("POST participacoes") })
    }

    @Test fun simulacaoDoPassageiroEnviaSoOsPontosSemViagemId() = runTest(despachante) {
        val vm = pedidoPassageiro()
        vm.simular(ID_VIAGEM, "", "Rua B")
        runCurrent()
        assertEquals("POST viagens/$ID_VIAGEM/simular-pedido", api.pedidos.last())
        assertEquals(setOf("destino"), api.corpos.single().keySet())
        assertFalse("POST pedidos" in api.pedidos)
    }

    @Test fun simulacaoDoPassageiroSemPontosNaoChamaAApi() = runTest(despachante) {
        val vm = pedidoPassageiro()
        vm.simular(ID_VIAGEM, "", "")
        runCurrent()
        assertEquals(PedidoPassageiroVm.SEM_PONTOS, vm.erro)
        assertTrue(api.pedidos.isEmpty())
    }

    /** RC24-01 (RF-F004-22): esquecer a simulação tira o resultado sem chamar a API. */
    @Test fun rc2401EsquecerSimulacaoTiraOResultado() = runTest(despachante) {
        val vm = pedidoPassageiro()
        vm.simular(ID_VIAGEM, "Maia", "")
        runCurrent()
        assertTrue(vm.simulacao != null)
        val pedidosAntes = api.pedidos.size
        vm.esquecerSimulacao()
        assertTrue(vm.simulacao == null)
        assertEquals(pedidosAntes, api.pedidos.size)
    }

    @Test fun aceitarSemTentarSimularNaoChamaAApi() = runTest(despachante) {
        val vm = gestao()
        runCurrent()
        vm.decidir("R1", "aceitar")
        runCurrent()
        assertFalse(api.pedidos.any { it.startsWith("POST participacoes") })
    }

    @Test fun condutorNaoCancelaPedidos() = runTest(despachante) {
        // Só o passageiro cancela (AD-001): a gestão do condutor não aceita a ação.
        val vm = gestao()
        runCurrent()
        vm.decidir("R1", "cancelar")
        runCurrent()
        assertFalse(api.pedidos.any { it.startsWith("POST participacoes") })
    }

    @Test fun aceitarComMapasEmBaixoContinuaPossivel() = runTest(despachante) {
        api.simularResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        val vm = gestao()
        runCurrent()
        vm.simular("R1")
        runCurrent()
        assertEquals("Serviço de mapas indisponível.", vm.erro)
        assertEquals(GestaoPedidosVm.SIMULACAO_FALHOU, vm.aviso)
        assertEquals("R1", vm.pedidoSimulado)
        var depois = false
        vm.decidir("R1", "aceitar") { depois = true }
        runCurrent()
        assertTrue("POST participacoes/R1/aceitar" in api.pedidos)
        assertTrue(depois)
    }

    @Test fun eventoDoHubMantemASimulacaoDoPedidoPendente() = runTest(despachante) {
        // Um pedido novo de outro passageiro não desativa «Aceitar» a meio da decisão.
        api.pendentesResposta = Response.success(
            listOf(PassageiroDaViagem("R1", PASSAGEIRO, "Paula", null, null))
        )
        val vm = gestao()
        runCurrent()
        vm.simular("R1")
        runCurrent()
        api.pendentesResposta = Response.success(
            listOf(
                PassageiroDaViagem("R1", PASSAGEIRO, "Paula", null, null),
                PassageiroDaViagem("R2", "outro", "Pedro", null, null)
            )
        )
        vm.recarregarEmFundo()
        runCurrent()
        assertEquals(2, vm.pendentes?.size)
        assertEquals("R1", vm.pedidoSimulado)
        assertTrue(vm.simulacao != null)
    }

    @Test fun eventoDoHubTiraASimulacaoDoPedidoQueJaNaoEstaPendente() = runTest(despachante) {
        api.pendentesResposta = Response.success(
            listOf(PassageiroDaViagem("R1", PASSAGEIRO, "Paula", null, null))
        )
        val vm = gestao()
        runCurrent()
        vm.simular("R1")
        runCurrent()
        // A passageira cancelou o pedido entretanto.
        api.pendentesResposta = Response.success(emptyList())
        vm.recarregarEmFundo()
        runCurrent()
        assertEquals(null, vm.pedidoSimulado)
        assertEquals(null, vm.simulacao)
    }

    @Test fun simulacaoEnviaSoOPedidoId() = runTest(despachante) {
        val vm = gestao()
        runCurrent()
        vm.simular("R1")
        runCurrent()
        assertEquals(setOf("pedidoId"), api.corpos.single().keySet())
        assertEquals("R1", vm.pedidoSimulado)
    }

    @Test fun meusPedidosLeemAPaginaSeguinteDoHistorico() = runTest(despachante) {
        api.historicoResposta = Response.success(historicoComPedidos(pedidoPendente, total = 2))
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        assertTrue(vm.haMaisPedidos)
        vm.maisPedidos()
        runCurrent()
        assertEquals("GET historico?pagina=2&tamanho=20", api.pedidos.last())
        assertEquals(2, vm.meus.size)
        assertFalse(vm.haMaisPedidos)
    }

    @Test fun eventoDoHubMantemAsPaginasJaLidasDosMeusPedidos() = runTest(despachante) {
        api.historicoResposta = Response.success(historicoComPedidos(pedidoPendente, total = 2))
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        vm.maisPedidos()
        runCurrent()
        api.pedidos.clear()
        vm.recarregarEmFundo()
        runCurrent()
        // Relê as duas páginas já lidas: a lista não volta a ter só a primeira.
        assertEquals(
            listOf("GET historico?pagina=1&tamanho=20", "GET historico?pagina=2&tamanho=20"),
            api.pedidos
        )
        assertEquals(2, vm.meus.size)
        assertEquals(2, vm.paginaMeus)
    }

    @Test fun cancelarReleOsMeusPedidos() = runTest(despachante) {
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        vm.cancelar("R5")
        runCurrent()
        assertEquals(
            listOf("POST participacoes/R5/cancelar", "GET historico?pagina=1&tamanho=20"),
            api.pedidos.takeLast(2)
        )
    }

    @Test fun cancelarCom409MostraOTextoDaApiENaoReleALista() = runTest(despachante) {
        api.decidirResposta = erroDaApi(409, NAO_CANCELAVEL)
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        vm.cancelar("R5")
        runCurrent()
        assertEquals(NAO_CANCELAVEL, vm.erro)
        // A lista fica como estava: só a leitura inicial do histórico.
        assertEquals(1, api.pedidos.count { it.startsWith("GET historico") })
        assertFalse(vm.ocupado)
    }

    @Test fun cancelarNaViagemCom409MostraOTextoDaApiENaoAvisaOEcra() = runTest(despachante) {
        api.decidirResposta = erroDaApi(409, NAO_CANCELAVEL)
        val vm = pedidoPassageiro()
        var depois = false
        vm.cancelar("R5") { depois = true }
        runCurrent()
        assertEquals(NAO_CANCELAVEL, vm.erro)
        assertFalse(depois)
    }

    @Test fun passageiroCancelaOPedidoDoDetalheEAvisaOEcra() = runTest(despachante) {
        // O id vem de minhaParticipacao no detalhe: não se lê o histórico.
        var depois = false
        pedidoPassageiro().cancelar("R5") { depois = true }
        runCurrent()
        assertEquals(listOf("POST participacoes/R5/cancelar"), api.pedidos)
        assertTrue(depois)
    }

    @Test fun eProprioComparaSemMaiusculasEEFalsoSemSessao() {
        val comSessao = DetalheViagemVm(api) { "abc-1" }
        assertTrue(comSessao.eProprio("ABC-1"))
        assertFalse(comSessao.eProprio("abc-2"))
        assertFalse(comSessao.eProprio(null))
        assertFalse(DetalheViagemVm(api) { null }.eProprio("abc-1"))
    }

    @Test fun chaveDoVmSeparaClassesComOMesmoId() {
        // O destino guarda um ViewModel por chave: o detalhe e as participações da mesma viagem
        // não se podem substituir um ao outro.
        val detalhe = chaveDoVm(DetalheViagemVm::class.java, ID_VIAGEM)
        val gestao = chaveDoVm(GestaoPedidosVm::class.java, ID_VIAGEM)
        assertNotEquals(detalhe, gestao)
        assertEquals(null, chaveDoVm(DetalheViagemVm::class.java, null))
    }

    @Test fun conversasLeemOEnvelopeEPedemAPaginaSeguinte() = runTest(despachante) {
        api.conversasResposta = Response.success(
            daApi(
                "{\"total\":21,\"pagina\":1,\"tamanho\":20,\"conversas\":[" +
                    "{\"outroUtilizadorId\":\"B\",\"outroUtilizadorNome\":\"Rui\"," +
                    "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"Olá\"," +
                    "\"ultimaMensagemEm\":\"2026-11-20T10:00:00Z\"}]}"
            )
        )
        val vm = ConversasVm(api) { PASSAGEIRO }
        vm.listar()
        runCurrent()
        assertEquals(1, vm.conversas.size)
        assertTrue(vm.haMais)
        vm.mais()
        runCurrent()
        assertEquals("GET mensagens/conversas?pagina=2&tamanho=20", api.pedidos.last())
        // A API falsa devolve a mesma conversa na página 2: não entra duas vezes (RC25-10).
        assertEquals(1, vm.conversas.size)
        assertFalse(vm.haMais)
    }

    @Test fun conversaConsigoProprioNaoChamaAApi() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(PASSAGEIRO)
        runCurrent()
        vm.enviar("Olá") {}
        vm.atualizar()
        runCurrent()
        assertTrue(api.pedidos.isEmpty())
        assertEquals("Não podes consultar uma conversa contigo próprio.", vm.erro)
    }

    @Test fun mensagemEnviaSoDestinatarioEConteudo() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        vm.enviar(" Olá ") {}
        runCurrent()
        val corpo = api.corpos.single()
        assertEquals(setOf("destinatarioId", "conteudo"), corpo.keySet())
        assertEquals("Olá", corpo.get("conteudo").asString)
    }

    @Test fun enviarAceitaMilCaracteresAposRemoverEspacos() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        val texto = "x".repeat(1000)
        vm.enviar(" $texto ") {}
        runCurrent()
        vm.enviar(texto + "x") {}
        runCurrent()
        assertEquals(texto, api.corpos.single().get("conteudo").asString)
    }

    /** RNF-SEG-12: o texto com «<» vai tal e qual no POST; a app não o escapa nem o altera. */
    @Test fun mensagemComMenorQueEEnviadaTalEQual() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        val texto = "<script>alert(1)</script> a < b"
        vm.enviar(texto) {}
        runCurrent()
        assertTrue("POST mensagens" in api.pedidos)
        assertEquals(texto, api.corpos.single().get("conteudo").asString)
    }

    @Test fun mensagensAnterioresUsamAntesDeComAMaisAntiga() = runTest(despachante) {
        // Uma página cheia (50) quer dizer que pode haver mensagens anteriores.
        api.mensagensResposta = Response.success(
            (1..50).map { MensagemIndividual("M$it", CONDUTOR, PASSAGEIRO, "m$it", "") }
        )
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        assertTrue(vm.haAnteriores)
        api.mensagensResposta = Response.success(
            listOf(MensagemIndividual("M0", CONDUTOR, PASSAGEIRO, "m0", ""))
        )
        vm.anteriores()
        runCurrent()
        assertEquals("GET mensagens/conversa/$CONDUTOR?antesDe=M1", api.pedidos.last())
        assertEquals("M0", vm.mensagens.first().id)
        assertFalse(vm.haAnteriores)
    }

    @Test fun pollingJuntaSoAsMensagensNovas() = runTest(despachante) {
        val primeira = MensagemIndividual("M1", CONDUTOR, PASSAGEIRO, "Olá", "")
        api.mensagensResposta = Response.success(listOf(primeira))
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        val segunda = MensagemIndividual("M2", CONDUTOR, PASSAGEIRO, "Já cheguei", "")
        api.mensagensResposta = Response.success(listOf(primeira, segunda))
        vm.atualizar()
        runCurrent()
        assertEquals(listOf("M1", "M2"), vm.mensagens.map { it.id })
    }

    @Test fun enviarMantemAsMensagensAnterioresJaLidas() = runTest(despachante) {
        // O envio relê só as 50 recentes; as anteriores já mostradas não podem desaparecer.
        api.mensagensResposta = Response.success(
            (1..50).map { MensagemIndividual("M$it", CONDUTOR, PASSAGEIRO, "m$it", "") }
        )
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        api.mensagensResposta = Response.success(
            listOf(MensagemIndividual("M0", CONDUTOR, PASSAGEIRO, "m0", ""))
        )
        vm.anteriores()
        runCurrent()
        val enviada = MensagemIndividual("M51", PASSAGEIRO, CONDUTOR, "Olá", "")
        api.mensagensResposta = Response.success(
            (2..50).map { MensagemIndividual("M$it", CONDUTOR, PASSAGEIRO, "m$it", "") } + enviada
        )
        vm.enviar("Olá") {}
        runCurrent()
        assertEquals("M0", vm.mensagens.first().id)
        assertEquals("M51", vm.mensagens.last().id)
        assertEquals(52, vm.mensagens.size)
    }

    /** Página de teste com uma mensagem por segundo, da mais antiga para a mais recente. */
    private fun paginaDeMensagens(inicio: Int, fim: Int) = (inicio..fim).map {
        MensagemIndividual(
            "M$it",
            CONDUTOR,
            PASSAGEIRO,
            "m$it",
            Instant.ofEpochSecond(it.toLong()).toString()
        )
    }

    @Test fun pollingRecuperaAsPaginasEmFaltaERepeteAposUmaFalha() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        api.mensagensResposta = Response.success(paginaDeMensagens(2, 51))
        api.mensagensPorCursor["M2"] = Response.success(paginaDeMensagens(1, 1))
        vm.abrir(CONDUTOR)
        runCurrent()
        vm.anteriores()
        runCurrent()

        api.mensagensResposta = Response.success(paginaDeMensagens(111, 160))
        api.mensagensPorCursor["M111"] = Response.success(paginaDeMensagens(61, 110))
        api.mensagensPorCursor["M61"] = erroDaApi(503, "Indisponível")
        vm.atualizar()
        runCurrent()
        assertEquals((1..51).map { "M$it" }, vm.mensagens.map { it.id })
        assertEquals("", vm.erro)

        api.mensagensPorCursor["M61"] = Response.success(paginaDeMensagens(11, 60))
        vm.atualizar()
        runCurrent()
        assertEquals(
            listOf(
                "GET mensagens/conversa/$CONDUTOR?antesDe=M111",
                "GET mensagens/conversa/$CONDUTOR?antesDe=M61"
            ),
            api.pedidos.takeLast(2)
        )
        assertEquals((1..160).map { "M$it" }, vm.mensagens.map { it.id })
        assertFalse(vm.haAnteriores)
    }

    @Test fun primeiraRajadaNumaConversaVaziaTambemPercorreOCursor() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        api.mensagensResposta = Response.success(paginaDeMensagens(11, 60))
        api.mensagensPorCursor["M11"] = Response.success(paginaDeMensagens(1, 10))
        vm.atualizar()
        runCurrent()
        assertEquals("GET mensagens/conversa/$CONDUTOR?antesDe=M11", api.pedidos.last())
        assertEquals((1..60).map { "M$it" }, vm.mensagens.map { it.id })
        assertFalse(vm.haAnteriores)
    }

    @Test
    fun pollingNaoDuplicaUmaConsultaNemAlteraAConversaAbertaEntretanto() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR, "Carla")
        runCurrent()
        val espera = CompletableDeferred<Unit>()
        api.esperaAoLerMensagens = espera
        api.mensagensResposta = Response.success(paginaDeMensagens(1, 1))
        vm.atualizar()
        runCurrent()
        vm.atualizar()
        runCurrent()
        assertEquals(2, api.pedidos.size) // A leitura inicial e a consulta pendente.

        api.esperaAoLerMensagens = null
        api.mensagensResposta = Response.success(emptyList())
        vm.abrir("OUTRO", "Rui")
        runCurrent()
        espera.complete(Unit)
        runCurrent()
        assertEquals("Rui", vm.nome)
        assertTrue(vm.lida)
        assertTrue(vm.mensagens.isEmpty())
    }

    @Test fun pollingQueFalhaNaoMostraErro() = runTest(despachante) {
        val vm = ConversaVm(api) { PASSAGEIRO }
        vm.abrir(CONDUTOR)
        runCurrent()
        api.mensagensResposta = erroDaApi(503, "Serviço indisponível.")
        vm.atualizar()
        runCurrent()
        assertEquals("", vm.erro)
    }

    @Test fun abrirDetalhePedeDetalheERota() = runTest(despachante) {
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertEquals(listOf("GET viagens/$ID_VIAGEM", "GET rotas/viagens/$ID_VIAGEM"), api.pedidos)
        assertEquals("Barcelos", vm.detalhe?.origem)
        assertFalse(vm.souCondutor)
    }

    @Test fun condutorDeViagemConcluidaPodeAvaliarSemPedirOsPassageiros() = runTest(despachante) {
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        val vm = DetalheViagemVm(api) { CONDUTOR }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertTrue(vm.podeAvaliar)
        assertFalse("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun detalheQueFalhaNaoPedeARota() = runTest(despachante) {
        api.detalheResposta = erroDaApi(404, "Viagem não encontrada.")
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertEquals(listOf("GET viagens/$ID_VIAGEM"), api.pedidos)
        assertEquals("Viagem não encontrada.", vm.erro)
    }

    @Test fun notificacoesSoMostramSeguinteAteAoTotalDePaginas() = runTest(despachante) {
        api.notificacoesResposta = Response.success(
            daApi("{\"itens\":[],\"pagina\":1,\"totalPaginas\":1,\"naoLidas\":0}")
        )
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        assertFalse(vm.haSeguinte)
    }

    @Test fun eventoDoHubReleANotificacoesComUmaTarefaEmCurso() = runTest(despachante) {
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        // «Marcar como lida» fica à espera da resposta: há uma tarefa em curso.
        api.esperaAoLer = CompletableDeferred()
        vm.ler("N1")
        runCurrent()
        assertTrue(vm.ocupado)
        vm.recarregarEmFundo()
        runCurrent()
        assertEquals(2, api.pedidos.count { it.startsWith("GET notificacoes") })
        api.esperaAoLer?.complete(Unit)
        runCurrent()
        assertFalse(vm.ocupado)
    }

    @Test fun eventoDoHubNasNotificacoesNaoApagaOErro() = runTest(despachante) {
        api.notificacoesResposta = erroDaApi(503, "Serviço indisponível.")
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        api.notificacoesResposta = Response.success(
            daApi("{\"itens\":[],\"pagina\":1,\"totalPaginas\":1,\"naoLidas\":0}")
        )
        vm.recarregarEmFundo()
        runCurrent()
        assertEquals("Serviço indisponível.", vm.erro)
        assertEquals(0, vm.caixa?.naoLidas)
    }

    @Test fun pesquisaEnviaSoOsFiltrosPreenchidos() = runTest(despachante) {
        val vm = PesquisaVm(api) { PASSAGEIRO }
        vm.procurar("Barcelos", " ", "", "")
        runCurrent()
        assertEquals(
            "GET pesquisa/viagens {origem=Barcelos, pagina=1, tamanho=20}",
            api.pedidos.single()
        )
    }

    @Test fun pesquisaConverteDataEHoraParaOFormatoDaApi() = runTest(despachante) {
        val vm = PesquisaVm(api) { PASSAGEIRO }
        vm.procurar("", "", "01/12/2099", "09:30")
        runCurrent()
        assertTrue(api.pedidos.single().contains("data=2099-12-01"))
        assertTrue(api.pedidos.single().contains("hora=09:30"))
    }

    @Test fun pesquisaComDataInvalidaNaoChamaAApi() = runTest(despachante) {
        val vm = PesquisaVm(api) { PASSAGEIRO }
        vm.procurar("", "", "2099-12-01", "")
        runCurrent()
        assertEquals(PesquisaVm.DATA_INVALIDA, vm.erro)
        assertTrue(api.pedidos.isEmpty())
    }

    /**
     * TSM-025 (RNF-USA-02): depois de uma pesquisa com resultados, uma falha da API mostra só o
     * erro; a lista e o total anteriores desaparecem, para a falha não parecer um resultado.
     */
    @Test fun pesquisaComFalhaDaApiApagaOResultadoAnterior() = runTest(despachante) {
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{\"id\":\"V1\"," +
                    "\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2," +
                    "\"pontosAdicionais\":0}]}"
            )
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        vm.procurar("Barcelos", "", "", "")
        runCurrent()
        assertEquals(1, vm.viagens.size)

        api.pesquisaResposta = erroDaApi(503, "Serviço indisponível.")
        vm.procurar("Barcelos", "", "", "")
        runCurrent()

        assertEquals("Serviço indisponível.", vm.erro)
        assertTrue(vm.viagens.isEmpty())
        assertEquals(0, vm.total)
        assertFalse(vm.pesquisou)
        assertFalse(vm.haSeguinte)
    }

    /**
     * B8 da revisão da E3 (decisão: a mesma regra da pesquisa): uma falha ao pedir a página
     * seguinte também mostra só o erro; a lista some, a página volta a 1 e «Seguinte» fica
     * inativo até nova pesquisa. «Pesquisar» repete com os filtros escritos e volta à página 1.
     */
    @Test fun falhaNaPaginaSeguinteApagaOResultadoEPedeNovaPesquisa() = runTest(despachante) {
        val viagem = "{\"id\":\"V1\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
            "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2}"
        val paginaUm = Response.success(
            daApi<PaginaPesquisa>(
                "{\"total\":25,\"pagina\":1,\"tamanho\":20,\"viagens\":[$viagem]}"
            )
        )
        api.pesquisaResposta = paginaUm
        val vm = PesquisaVm(api) { PASSAGEIRO }
        vm.procurar("Barcelos", "", "", "")
        runCurrent()
        assertTrue(vm.haSeguinte)

        api.pesquisaResposta = erroDaApi(503, "Serviço indisponível.")
        vm.mudarPagina(2)
        runCurrent()
        assertEquals("Serviço indisponível.", vm.erro)
        assertTrue(vm.viagens.isEmpty())
        assertEquals(1, vm.pagina)
        assertFalse(vm.pesquisou)
        assertFalse(vm.haSeguinte)

        api.pesquisaResposta = paginaUm
        vm.procurar("Barcelos", "", "", "")
        runCurrent()
        assertEquals(1, vm.viagens.size)
        assertEquals(1, vm.pagina)
        assertTrue(api.pedidos.last().contains("pagina=1"))
    }

    /** Viagem concluída do condutor `C` com o passageiro `P` aceite. */
    private fun viagemConcluidaComPassageiro() {
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        api.passageirosResposta =
            Response.success(listOf(PassageiroDaViagem(null, PASSAGEIRO, "Paulo", null, null)))
    }

    @Test fun avaliacoesListamOsOutrosParticipantesSemOProprio() = runTest(despachante) {
        viagemConcluidaComPassageiro()
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertEquals(listOf(CONDUTOR), vm.participantes.map { it.id })
        // O 404 de «/minha» quer dizer que ainda não avaliou: não é erro.
        assertEquals(null, vm.participantes.single().minha)
        assertEquals("", vm.erro)
    }

    @Test fun primeiraAvaliacaoUsaPostComViagemAvaliadoEValor() = runTest(despachante) {
        viagemConcluidaComPassageiro()
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        vm.avaliar(ID_VIAGEM, vm.participantes.single(), 4)
        runCurrent()
        assertEquals("POST avaliacoes", api.pedidos.last())
        assertEquals(setOf("viagemId", "avaliadoId", "classificacao"), api.corpos.single().keySet())
        assertEquals(4, vm.participantes.single().minha)
        assertEquals(AvaliacoesVm.AVALIACAO_GUARDADA, vm.aviso)
    }

    @Test fun avaliacaoExistenteEAlteradaComPut() = runTest(despachante) {
        viagemConcluidaComPassageiro()
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(2, "2026-11-20T10:00:00Z"))
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertEquals(2, vm.participantes.single().minha)
        vm.avaliar(ID_VIAGEM, vm.participantes.single(), 5)
        runCurrent()
        assertEquals("PUT avaliacoes/utilizadores/$CONDUTOR", api.pedidos.last())
        assertEquals(setOf("classificacao"), api.corpos.single().keySet())
        assertEquals(5, vm.participantes.single().minha)
    }

    @Test fun avaliacaoForaDeUmACincoNaoChamaAApi() = runTest(despachante) {
        viagemConcluidaComPassageiro()
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        vm.avaliar(ID_VIAGEM, vm.participantes.single(), 6)
        runCurrent()
        assertFalse(api.pedidos.any { it.startsWith("POST avaliacoes") })
    }

    /** RC27-02: uma falha de «/minha» que não é 404 mostra o erro, nunca «ainda não avaliaste». */
    @Test fun rc2702FalhaDeMinhaMostraOErroEPermiteRepetir() = runTest(despachante) {
        viagemConcluidaComPassageiro()
        api.minhaAvaliacaoResposta = erroDaApi(500)
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertTrue(vm.leituraFalhou)
        assertTrue(vm.participantes.isEmpty())
        assertNotEquals("", vm.erro)
        // Repetir com a API de volta: o valor já dado aparece e o toque seguinte fará PUT.
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(3, "2026-11-20T10:00:00Z"))
        vm.carregar(ID_VIAGEM)
        runCurrent()
        assertFalse(vm.leituraFalhou)
        assertEquals(3, vm.participantes.single().minha)
        assertEquals("", vm.erro)
    }

    /** RC27-D1: no perfil, com avaliação própria, mostra-a, altera-a com PUT e relê a média. */
    @Test fun rc27d1PerfilComAvaliacaoAlteraComPutERelEAMedia() = runTest(despachante) {
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(3, "2026-11-20T10:00:00Z"))
        api.resumoResposta = Response.success(ResumoAvaliacoes(5.0, 1))
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        vm.carregar(CONDUTOR)
        runCurrent()
        assertEquals(EstadoAvaliacaoPerfil.AVALIADA, vm.estado)
        assertEquals(3, vm.minha?.classificacao)
        assertFalse(api.pedidos.any { it.endsWith("/viagem-comum") })
        vm.avaliar(CONDUTOR, 5)
        runCurrent()
        assertTrue("PUT avaliacoes/utilizadores/$CONDUTOR" in api.pedidos)
        assertEquals(setOf("classificacao"), api.corpos.single().keySet())
        assertEquals("GET avaliacoes/utilizadores/$CONDUTOR", api.pedidos.last())
        assertEquals(5, vm.minha?.classificacao)
        assertEquals(ResumoAvaliacoes(5.0, 1), vm.resumo)
        assertEquals(AvaliacoesVm.AVALIACAO_GUARDADA, vm.aviso)
    }

    /** RC27-D1: sem avaliação e com viagem em comum, cria-a com POST e o viagemId recebido. */
    @Test fun rc27d1PerfilSemAvaliacaoComViagemCriaComPost() = runTest(despachante) {
        api.viagemEmComumResposta = Response.success(ViagemEmComum("V-COMUM"))
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        vm.carregar(CONDUTOR)
        runCurrent()
        assertEquals(EstadoAvaliacaoPerfil.POR_AVALIAR, vm.estado)
        vm.avaliar(CONDUTOR, 4)
        runCurrent()
        assertTrue("POST avaliacoes" in api.pedidos)
        val corpo = api.corpos.single()
        assertEquals("V-COMUM", corpo.get("viagemId").asString)
        assertEquals(CONDUTOR, corpo.get("avaliadoId").asString)
        assertEquals(4, corpo.get("classificacao").asInt)
        assertEquals(EstadoAvaliacaoPerfil.AVALIADA, vm.estado)
        assertEquals(ResumoAvaliacoes(4.0, 1), vm.resumo)
    }

    /** RC27-D1: sem avaliação nem viagem em comum (404 e 404), não há botões. */
    @Test fun rc27d1PerfilSemViagemEmComumNaoPermiteAvaliar() = runTest(despachante) {
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        vm.carregar(CONDUTOR)
        runCurrent()
        assertEquals(EstadoAvaliacaoPerfil.SEM_VIAGEM, vm.estado)
        assertEquals("", vm.erro)
    }

    /** RC27-D1: uma falha que não é 404, em «/minha» ou em «/viagem-comum», dá ERRO com a mensagem. */
    @Test fun rc27d1PerfilFalhaQueNaoE404MostraErro() = runTest(despachante) {
        api.minhaAvaliacaoResposta = erroDaApi(500)
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        vm.carregar(CONDUTOR)
        runCurrent()
        assertEquals(EstadoAvaliacaoPerfil.ERRO, vm.estado)
        assertNotEquals("", vm.erro)
        assertFalse(api.pedidos.any { it.endsWith("/viagem-comum") })

        api.minhaAvaliacaoResposta = erroDaApi(404, "Sem avaliação.")
        api.viagemEmComumResposta = erroDaApi(503, "Serviço indisponível.")
        vm.carregar(CONDUTOR)
        runCurrent()
        assertEquals(EstadoAvaliacaoPerfil.ERRO, vm.estado)
        assertEquals("Serviço indisponível.", vm.erro)
    }

    @Test fun historicoTemSeguinteEnquantoUmaListaTiverMais() = runTest(despachante) {
        api.historicoResposta = Response.success(historicoComPedidos(total = 21))
        val vm = HistoricoVm(api) { PASSAGEIRO }
        vm.carregar()
        runCurrent()
        assertTrue(vm.haSeguinte)
        vm.carregar(2)
        runCurrent()
        assertEquals("GET historico?pagina=2&tamanho=20", api.pedidos.last())
        assertFalse(vm.haSeguinte)
    }
}
