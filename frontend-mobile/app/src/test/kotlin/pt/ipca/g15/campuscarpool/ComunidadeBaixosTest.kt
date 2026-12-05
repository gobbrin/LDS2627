package pt.ipca.g15.campuscarpool

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.PaginaHistorico
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService
import pt.ipca.g15.campuscarpool.data.remote.ViagemEmComum
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.EstimativaCusto
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfil
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacaoPerfilVm
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.AvaliacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.AvisosScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.AvisosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ConversasVm
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.DetalheViagemVm
import pt.ipca.g15.campuscarpool.ui.comunidade.GestaoPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoVm
import pt.ipca.g15.campuscarpool.ui.comunidade.MensagensScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PUSH_ATIVO
import pt.ipca.g15.campuscarpool.ui.comunidade.PUSH_INATIVO
import pt.ipca.g15.campuscarpool.ui.comunidade.ParticipacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PedidoPassageiroVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_CONVERSAS
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_REGISTOS
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_RESULTADOS
import pt.ipca.g15.campuscarpool.ui.comunidade.Separador
import pt.ipca.g15.campuscarpool.ui.comunidade.motivoSemPedido
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDaDistancia
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDoCondutor
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDoCusto
import pt.ipca.g15.campuscarpool.ui.perfil.EstadoPerfilPublico
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilPublicoScreen
import retrofit2.Response

/**
 * Achados de severidade baixa do mobile corrigidos na RC4 (`9-m4/64-rc4-baixos-mobile.md`).
 * Cada teste diz o achado que prova; o Robolectric corre com a língua da máquina em inglês, o
 * que também prova que os números não dependem dela.
 */
@RunWith(RobolectricTestRunner::class)
class ComunidadeBaixosTest {
    @get:Rule val compose = createComposeRule()
    private val api = ComunidadeApiFalsa()

    /** Ecrãs sem deslocamento próprio, dentro de uma coluna que desliza. */
    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { conteudo() }
            }
        }
        compose.waitForIdle()
    }

    /** Ecrãs com `Pagina`, que já têm deslocamento próprio. */
    private fun mostrarPagina(conteudo: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { conteudo() } }
        compose.waitForIdle()
    }

    private fun clicar(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun existe(texto: String) = compose.onNodeWithText(texto).assertExists()

    private fun naoExiste(texto: String) =
        compose.onNodeWithText(texto, substring = true).assertDoesNotExist()

    /** Detalhe da viagem `ID_VIAGEM` visto por `utilizador`. */
    private fun detalhe(utilizador: String = PASSAGEIRO) {
        val vm = DetalheViagemVm(api) { utilizador }
        mostrarPagina { DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm) }
    }

    /** RV66-09: ao voltar à app, o estado do push é relido (a permissão pode ter sido retirada). */
    @Test fun rv6609EstadoDoPushRelidoAoVoltarAApp() {
        val dono = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        dono.lifecycle.currentState = Lifecycle.State.RESUMED
        var ativo = true
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            CompositionLocalProvider(LocalLifecycleOwner provides dono) {
                NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { ativo })
            }
        }
        existe(PUSH_ATIVO)
        compose.runOnUiThread { dono.lifecycle.currentState = Lifecycle.State.STARTED }
        ativo = false
        compose.runOnUiThread { dono.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        existe(PUSH_INATIVO)
    }

    // ---------- Formatos em pt-PT e textos ----------

    /** RC23-06, RC27-12: distância e classificação com vírgula; sem média, só «Sem avaliações». */
    @Test fun rc2306NumerosComVirgulaComoNoWeb() {
        assertEquals("21,5 km · 25 min", textoDaDistancia(21.5, 25))
        // A partir de uma hora, em horas e minutos, como no web.
        assertEquals("78,5 km · 1 h 11 min", textoDaDistancia(78.5, 71))
        assertEquals("55,0 km · 1 h 0 min", textoDaDistancia(55.0, 60))
        assertEquals("Indisponível km · Indisponível min", textoDaDistancia(null, null))
        assertEquals("Condutor: Carla · Classificação 4,3", textoDoCondutor("Carla", 4.3))
        assertEquals("Condutor: Carla · Sem avaliações", textoDoCondutor("Carla", null))
    }

    /** RC23-06, RC23-07 (RF-F008-11): custo em euros com vírgula e «valor indicativo». */
    @Test fun rc2307CustoEmEurosComAIndicacaoDeValorIndicativo() {
        val v = detalheComunidade.copy(estimativaCusto = EstimativaCusto(10.0, 5.0, "EUR"))
        val texto = textoDoCusto(v)
        assertEquals(
            "Custo indicativo: 5,00 € por participante (total 10,00 €). Valor indicativo para " +
                "dividir despesas: não é um preço nem um pagamento.",
            texto
        )
        assertTrue(texto.contains("valor indicativo", ignoreCase = true))
        // Sem estimativa, o motivo da API.
        val semCusto = detalheComunidade.copy(estimativaIndisponivelMotivo = "Sem rota.")
        assertEquals("Custo indicativo: Sem rota.", textoDoCusto(semCusto))
        assertEquals(
            "Custo indicativo: Estimativa de custo indisponível.",
            textoDoCusto(
                detalheComunidade.copy(estimativaCusto = null, estimativaIndisponivelMotivo = null)
            )
        )
    }

    /** RC23-20: o estado da viagem aparece com acento no detalhe. */
    @Test fun rc2320DetalheDeViagemConcluidaDizConcluida() {
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        detalhe()
        compose.onNodeWithText("· Concluída ·", substring = true).assertExists()
        naoExiste("Concluida")
    }

    /** RC27-11: o mesmo no histórico. */
    @Test fun rc2711HistoricoDeViagemConcluidaDizConcluida() {
        api.historicoResposta = Response.success(historicoComUmaViagem("Concluida"))
        val vm = HistoricoVm(api) { CONDUTOR }
        mostrar { HistoricoScreen({}, vm) }
        existe("01/12/2026 às 09:30 · Concluída")
    }

    /**
     * RC24-16: a simulação do condutor mostra os quilómetros com vírgula e o diálogo de decisão
     * diz de quem é o pedido.
     */
    @Test fun rc2416SimulacaoComVirgulaEDialogoComONome() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        participacoes(CONDUTOR)
        clicar("Simular")
        existe("Original: 20,0 km / 20 min")
        existe("Simulada: 22,5 km / 24 min")
        existe("Desvio: 2,5 km / 4 min")
        clicar("Aceitar")
        existe("Confirmas que pretendes aceitar o pedido de Paulo?")
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
        assertTrue("POST participacoes/R1/aceitar" in api.pedidos)
    }

    /** RC27-C2: o perfil usa a mesma média com vírgula da pesquisa, em qualquer língua. */
    @Test fun rc27c2PerfilMostraAMediaComVirgula() {
        val publico = perfilPublicoDeTeste.copy(classificacaoMedia = 4.3, totalAvaliacoes = 3)
        // O perfil público já tem deslocamento próprio (`EcraDeslocavel`).
        mostrarPagina { PerfilPublicoScreen(EstadoPerfilPublico(perfil = publico), {}, {}) }
        existe("Classificação: 4,3 / 5 (3 avaliações)")
    }

    /** Achado novo (54): se a rota falhar, o detalhe aparece na mesma e o erro fica visível. */
    @Test fun detalheMostraOErroDaRotaSemEsconderAViagem() {
        api.rotaResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        detalhe()
        existe("A rota está indisponível: Serviço de mapas indisponível.")
        existe("Barcelos → Braga")
        existe("Pedir ou gerir participação")
    }

    /** Participações da viagem `viagem`, vistas por `utilizador`. */
    private fun participacoes(
        utilizador: String,
        viagem: DetalhesViagem = detalheComunidade,
        abrirPerfil: (String) -> Unit = {}
    ): GestaoPedidosVm {
        val gestao = GestaoPedidosVm(api) { utilizador }
        val passageiro = PedidoPassageiroVm(api) { utilizador }
        mostrar {
            ParticipacoesScreen(
                viagem,
                souCondutor = utilizador == CONDUTOR,
                atualizarViagem = {},
                abrirPerfil = abrirPerfil,
                gestao = gestao,
                passageiro = passageiro
            )
        }
        return gestao
    }

    /** Número de pedidos à API que começam por `inicio`. */
    private fun quantos(inicio: String) = api.pedidos.count { it.startsWith(inicio) }

    // ---------- Pesquisa e pedidos ----------

    /** RC23-08: «Seguinte» usa os filtros da pesquisa feita, não o que se escreveu depois. */
    @Test fun rc2308SeguinteUsaOsFiltrosDaPesquisaFeita() {
        api.pesquisaResposta = Response.success(
            daApi("{\"total\":25,\"pagina\":1,\"tamanho\":20,\"viagens\":[]}")
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        compose.onNodeWithTag("comunidade-Origem").performTextInput("Porto")
        clicar("Pesquisar")
        compose.onNodeWithTag("comunidade-Origem").performTextReplacement("Braga")
        clicar("Seguinte")
        val ultimo = api.pedidos.last()
        assertEquals("GET pesquisa/viagens {origem=Porto, pagina=2, tamanho=20}", ultimo)
    }

    /** RC23-09 (UC-F003-01 E2): nada antes de pesquisar; sem resultados, sugere outros filtros. */
    @Test fun rc2309SemTotalAntesDePesquisarESugestaoSemResultados() {
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        naoExiste("viagens encontradas")
        naoExiste(SEM_RESULTADOS)
        clicar("Pesquisar")
        existe("0 viagens encontradas")
        existe(SEM_RESULTADOS)
    }

    /** O1 (68): com um só lugar, a pesquisa diz «1 lugar disponível», como no web. */
    @Test fun o1PesquisaComUmLugarUsaOSingular() {
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{\"id\":\"V1\"," +
                    "\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":1," +
                    "\"pontosAdicionais\":0}]}"
            )
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        clicar("Pesquisar")
        // Desenho A (A3): os lugares têm linha própria, sem a data antes.
        existe("1 lugar disponível")
        naoExiste("1 lugares")
    }

    /** O1 (68): o mesmo na secção «Participações»; com dois lugares fica o plural. */
    @Test fun o1ParticipacoesComUmLugarUsaOSingular() {
        participacoes(PASSAGEIRO, detalheComunidade.copy(lugaresDisponiveis = 1))
        existe("Barcelos → Braga · 1 lugar disponível")
        naoExiste("1 lugares")
    }

    @Test fun o1ParticipacoesComDoisLugaresUsaOPlural() {
        participacoes(PASSAGEIRO)
        existe("Barcelos → Braga · 2 lugares disponíveis")
    }

    /** RC24-09 (UC-F004-02): lista vazia dita; cada pedido com a data e o perfil de quem pediu. */
    @Test fun rc2409PendentesComDataEPerfilEListaVaziaDita() {
        participacoes(CONDUTOR)
        existe("Não há pedidos por decidir.")
        existe("Ainda não há passageiros aceites.")
    }

    @Test fun rc2409PedidoMostraADataEAbreOPerfil() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        var perfil = ""
        participacoes(CONDUTOR) { perfil = it }
        naoExiste("Não há pedidos por decidir.")
        existe("Pedido em 20/11/2099 às 10:00")
        clicar("Paulo")
        assertEquals(PASSAGEIRO, perfil)
    }

    /** RC24-11 (RF-F004-01): viagem já partida, sem lugares ou não ativa: motivo e sem formulário. */
    @Test fun rc2411MotivoQuandoAViagemNaoAceitaPedidos() {
        val agora = Instant.parse("2026-12-01T10:00:00Z")
        val partida = detalheComunidade.copy(partidaEm = "2026-12-01T09:59:00Z")
        val motivo = motivoSemPedido(partida, agora)
        assertEquals("Esta viagem já não aceita pedidos (já partiu).", motivo)
        assertEquals(
            "Esta viagem não tem lugares disponíveis.",
            motivoSemPedido(detalheComunidade.copy(lugaresDisponiveis = 0), agora)
        )
        assertEquals(
            "Esta viagem já não aceita pedidos (não está ativa).",
            motivoSemPedido(detalheComunidade.copy(estado = "Concluida"), agora)
        )
        assertEquals(null, motivoSemPedido(detalheComunidade, agora))
    }

    @Test fun rc2411ViagemJaPartidaNaoMostraOFormulario() {
        participacoes(PASSAGEIRO, detalheComunidade.copy(partidaEm = "2020-01-01T09:00:00Z"))
        existe("Esta viagem já não aceita pedidos (já partiu).")
        naoExiste("Enviar pedido")
        naoExiste("Ver o impacto do meu pedido")
    }

    /** RC24-14: um 409 na simulação não convida a decidir e relê as listas. */
    @Test fun rc2414SimulacaoCom409NaoConvidaADecidirERelê() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        participacoes(CONDUTOR)
        api.simularResposta = erroDaApi(409, "Só é possível simular pedidos pendentes.")
        clicar("Simular")
        existe("Só é possível simular pedidos pendentes.")
        naoExiste(GestaoPedidosVm.SIMULACAO_FALHOU)
        compose.onNodeWithText("Aceitar").assertIsNotEnabled()
        assertEquals(2, quantos("GET viagens/$ID_VIAGEM/pedidos"))
    }

    /** RC24-14: um 409 ao decidir relê as listas (o pedido cancelado sai do ecrã). */
    @Test fun rc2414DecisaoCom409ReleAsListas() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        participacoes(CONDUTOR)
        api.decidirResposta = erroDaApi(409, "O pedido já foi cancelado.")
        api.pendentesResposta = Response.success(emptyList())
        clicar("Rejeitar")
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
        existe("O pedido já foi cancelado.")
        existe("Não há pedidos por decidir.")
        assertEquals(2, quantos("GET viagens/$ID_VIAGEM/pedidos"))
    }

    /** RC24-15: uma falha na releitura em fundo mantém as listas e não mostra erro. */
    @Test fun rc2415FalhaEmFundoMantemAsListas() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        val gestao = participacoes(CONDUTOR)
        api.pendentesResposta = erroDaApi(500, "Erro no servidor.")
        api.passageirosResposta = erroDaApi(500, "Erro no servidor.")
        gestao.recarregarEmFundo()
        compose.waitForIdle()
        existe("Rua A → destino da viagem")
        naoExiste("Erro no servidor.")
        assertEquals("", gestao.erro)
    }

    /**
     * O2 (68): «Atualizar pedidos» com os pedidos a falhar mostra o erro, mas mantém as listas
     * já lidas (não diz que não há pedidos nem passageiros aceites).
     */
    @Test fun o2AtualizarComFalhaMantemAsListasLidas() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        api.passageirosResposta = Response.success(listaDaApi<PassageiroDaViagem>(ACEITE))
        participacoes(CONDUTOR)
        api.pendentesResposta = erroDaApi(503, "Sem ligação ao servidor.")
        api.passageirosResposta = erroDaApi(503, "Sem ligação ao servidor.")
        clicar("Atualizar pedidos")
        existe("Sem ligação ao servidor.")
        existe("Rua A → destino da viagem")
        existe("origem da viagem → Rua B")
        naoExiste("Não há pedidos por decidir.")
        naoExiste("Ainda não há passageiros aceites.")
    }

    /** O2 (68): se as listas nunca chegaram a ser lidas, não se diz que estão vazias. */
    @Test fun o2ListasNuncaLidasNaoSeDizemVazias() {
        api.pendentesResposta = erroDaApi(503, "Sem ligação ao servidor.")
        api.passageirosResposta = erroDaApi(503, "Sem ligação ao servidor.")
        participacoes(CONDUTOR)
        existe("Sem ligação ao servidor.")
        naoExiste("Não há pedidos por decidir.")
        naoExiste("Ainda não há passageiros aceites.")
    }

    // ---------- Mensagens e avisos ----------

    /** Conversa da lista, no formato de `GET /mensagens/conversas`. */
    private fun conversa(id: String, nome: String) =
        "{\"outroUtilizadorId\":\"$id\",\"outroUtilizadorNome\":\"$nome\"," +
            "\"ultimaMensagemId\":\"M$id\",\"ultimaMensagem\":\"Olá\"," +
            "\"ultimaMensagemEm\":\"2026-11-21T15:30:00Z\"}"

    /** Página `pagina` de conversas (total 3, tamanho 2) com as duas conversas dadas. */
    private fun paginaDeConversas(pagina: Int, a: String, b: String) =
        "{\"total\":3,\"pagina\":$pagina,\"tamanho\":2,\"conversas\":[$a,$b]}"

    /** RC25-05 (UC-F005-02 A1): lista vazia diz como começar uma conversa. */
    @Test fun rc2505ListaDeConversasVaziaDizComoComecar() {
        val vm = ConversasVm(api) { PASSAGEIRO }
        mostrar { MensagensScreen({ _, _ -> }, vm) }
        existe(SEM_CONVERSAS)
    }

    /** RC25-05 (UC-F005-03 A1): conversa vazia, pronta a escrever. */
    @Test fun rc2505ConversaVaziaConvidaAEscrever() {
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina { ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false) }
        existe("Ainda não há mensagens. Escreve a primeira.")
    }

    /** RC25-05 (UC-F005-05 A1): sem avisos, diz-se. */
    @Test fun rc2505SemAvisosDizSe() {
        val vm = AvisosVm(api) { PASSAGEIRO }
        mostrar { AvisosScreen(ID_VIAGEM, false, true, vm) }
        existe("Ainda não há avisos nesta viagem.")
    }

    /** RC25-07: o limite vê-se («n/100») e um texto colado maior fica cortado no limite. */
    @Test fun rc2507AvisoMostraOLimiteECortaOTextoColado() {
        val vm = AvisosVm(api) { CONDUTOR }
        mostrar { AvisosScreen(ID_VIAGEM, true, true, vm) }
        existe("0/100")
        compose.onNodeWithText("Aviso aos passageiros aceites").performTextInput("a".repeat(120))
        compose.waitForIdle()
        existe("100/100")
        clicar("Publicar")
        assertEquals("a".repeat(100), api.corpos.last().get("conteudo").asString)
    }

    /** RC25-08 (UC-F005-04 passo 7): publicar confirma o envio. */
    @Test fun rc2508PublicarConfirmaOEnvio() {
        val vm = AvisosVm(api) { CONDUTOR }
        mostrar { AvisosScreen(ID_VIAGEM, true, true, vm) }
        compose.onNodeWithText("Aviso aos passageiros aceites").performTextInput("Atraso de 5 min")
        clicar("Publicar")
        existe(AvisosVm.AVISO_ENVIADO)
    }

    /** RC25-10: «Mais conversas» não repete uma conversa que mudou de página entretanto. */
    @Test fun rc2510MaisConversasSemRepetidas() {
        api.conversasResposta = Response.success(
            daApi(paginaDeConversas(1, conversa("A", "Ana"), conversa("B", "Bruno")))
        )
        val vm = ConversasVm(api) { PASSAGEIRO }
        mostrar { MensagensScreen({ _, _ -> }, vm) }
        api.conversasResposta = Response.success(
            daApi(paginaDeConversas(2, conversa("B", "Bruno"), conversa("C", "Carla")))
        )
        clicar("Mais conversas")
        assertEquals(listOf("A", "B", "C"), vm.conversas.map { it.outroUtilizadorId })
    }

    /** RC25-12: voltar a abrir a mesma conversa (rodar o ecrã) não relê nem apaga as mensagens. */
    @Test fun rc2512ReabrirAMesmaConversaMantemAsMensagens() {
        api.mensagensResposta = Response.success(
            listOf(MensagemIndividual("M1", CONDUTOR, PASSAGEIRO, "Olá", "2026-11-21T15:30:00Z"))
        )
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina { ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false) }
        compose.runOnIdle { vm.abrir(CONDUTOR, "Carla") }
        compose.waitForIdle()
        existe("Olá")
        assertEquals(1, quantos("GET mensagens/conversa/$CONDUTOR"))
    }

    /** A primeira mensagem que já se via mantém a posição ao carregar as anteriores (RF-F005-09). */
    @Test fun carregarMensagensAnterioresMantemAPosicao() {
        api.mensagensResposta = Response.success(
            (2..51).map {
                MensagemIndividual(
                    "M$it",
                    CONDUTOR,
                    PASSAGEIRO,
                    "Mensagem $it",
                    Instant.ofEpochSecond(it.toLong()).toString()
                )
            }
        )
        val primeira = MensagemIndividual(
            "M1",
            CONDUTOR,
            PASSAGEIRO,
            "Mensagem 1",
            Instant.ofEpochSecond(1).toString()
        )
        api.mensagensPorCursor["M2"] = Response.success(listOf(primeira))
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina { ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false) }
        val anterior = compose.onNodeWithText("Mensagem 2")
        val topo = anterior.fetchSemanticsNode().positionInRoot.y

        clicar("Mensagens anteriores")

        assertEquals("M1", vm.mensagens.first().id)
        assertEquals(topo, anterior.fetchSemanticsNode().positionInRoot.y, 1f)
    }

    /** A resposta de um envio conserva o texto que se escreveu entretanto (RF-F005-01). */
    @Test fun enviarMantemORascunhoEscritoEnquantoSeEspera() {
        val espera = CompletableDeferred<Unit>()
        api.esperaAoEnviarMensagem = espera
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina { ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false) }
        val campo = compose.onNodeWithText("Mensagem")
        campo.performTextInput("Primeira mensagem")
        clicar("Enviar")
        campo.performTextReplacement("Rascunho seguinte")

        compose.runOnIdle { espera.complete(Unit) }
        compose.waitForIdle()

        existe("Rascunho seguinte")
        assertEquals("Primeira mensagem", api.corpos.single().get("conteudo").asString)
    }

    // ---------- Notificações e push ----------

    /** Caixa com uma notificação `N1` («Pedido aceite», com viagem) por ler. */
    private fun caixaComUmaPorLer() {
        api.notificacoesResposta = Response.success(
            daApi(
                "{\"itens\":[{\"id\":\"N1\",\"viagemId\":\"$ID_VIAGEM\"," +
                    "\"tipo\":\"PedidoAceite\",\"titulo\":\"Pedido aceite\"," +
                    "\"conteudo\":\"Ok\",\"criadaEm\":\"2026-11-20T10:00:00Z\"," +
                    "\"lidaEm\":null}],\"pagina\":1,\"naoLidas\":1,\"totalPaginas\":1}"
            )
        )
    }

    /** Caixa de notificações vista por `P`, com o push desligado. */
    private fun mostrarCaixa() {
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar { NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { false }) }
    }

    /** RC26-05: em primeiro plano, o texto do servidor; sem ele, um texto que diz o que houve. */
    @Test fun rc2605TextoDoPushDizOQueAconteceu() {
        assertEquals(
            "Pedido rejeitado" to "A Carla rejeitou o teu pedido.",
            PedidosFirebaseService.textoDoPush(
                "PedidoRejeitado",
                "Pedido rejeitado",
                "A Carla rejeitou o teu pedido."
            )
        )
        val (titulo, texto) = PedidosFirebaseService.textoDoPush("PedidoRejeitado", null, null)
        assertEquals("Campus Carpool", titulo)
        assertTrue(texto.contains("rejeitado"))
    }

    /** RC26-05: a notificação mostrada leva o título e o texto recebidos. */
    @Test fun rc2605NotificacaoMostradaLevaOTextoDoServidor() {
        val servico = Robolectric.buildService(PedidosFirebaseService::class.java).create().get()
        servico.mostrar(mapOf("tipo" to "PedidoRejeitado"), 7, "Pedido rejeitado", "Rejeitado.")
        val manager = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(NotificationManager::class.java)
        val extras = shadowOf(manager).getNotification(7).extras
        assertEquals("Pedido rejeitado", extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Rejeitado.", extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    /** RC26-06 (UC-F006-01 A1 e passo 3): caixa vazia dita; a por ler diz «Nova». */
    @Test fun rc2606CaixaVaziaDitaEPorLerDizNova() {
        mostrarCaixa()
        existe("Não existem notificações.")
    }

    @Test fun rc2606NotificacaoPorLerDizNova() {
        caixaComUmaPorLer()
        mostrarCaixa()
        existe("Nova: Pedido aceite")
        naoExiste("Não existem notificações.")
    }

    /** RC26-07: mostra o estado do push e só o botão que o muda. */
    @Test fun rc2607MostraOEstadoDoPushEUmSoBotao() {
        var ativo = true
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            NotificacoesScreen(
                {},
                { _, _ -> },
                vm,
                ativarPush = { ativo = true },
                desativarPush = { ativo = false },
                pushAtivo = { ativo }
            )
        }
        existe(PUSH_ATIVO)
        naoExiste("Ativar push de pedidos")
        clicar("Desativar push")
        existe(PUSH_INATIVO)
        existe("Ativar push de pedidos")
        naoExiste("Desativar push")
    }

    /** RC26-10: cada botão diz de que notificação é. */
    @Test fun rc2610BotoesDizemDeQueNotificacaoSao() {
        caixaComUmaPorLer()
        mostrarCaixa()
        compose.onNodeWithContentDescription("Marcar como lida: Pedido aceite").assertExists()
        compose.onNodeWithContentDescription("Abrir viagem: Pedido aceite").assertExists()
    }

    // ---------- Histórico e avaliações ----------

    /** RC27-03 (UC-F007-01 E4): um 409 ao criar lê a avaliação existente e passa a «alterar». */
    @Test fun rc2703Com409PassaAAlterar() {
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        mostrar { AvaliacoesScreen(ID_VIAGEM, vm) }
        existe("Ainda não avaliaste.")
        api.avaliarResposta = erroDaApi(409, "Já existe uma avaliação tua para este utilizador.")
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(3, "2026-11-20T10:00:00Z"))
        clicar("4")
        existe("Já existe uma avaliação tua para este utilizador.")
        existe(AvaliacoesVm.PODE_ALTERAR)
        existe("A tua avaliação: 3 de 5")
        clicar("5")
        assertTrue("PUT avaliacoes/utilizadores/$CONDUTOR" in api.pedidos)
        existe("A tua avaliação: 5 de 5")
    }

    /** RC27-03: o mesmo no perfil público. */
    @Test fun rc2703PerfilCom409PassaAAlterar() {
        api.viagemEmComumResposta = Response.success(ViagemEmComum(ID_VIAGEM))
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        mostrar { AvaliacaoPerfil(CONDUTOR, vm) }
        api.avaliarResposta = erroDaApi(409, "Já existe uma avaliação tua para este utilizador.")
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(2, "2026-11-20T10:00:00Z"))
        clicar("4")
        existe("A tua avaliação: 2 de 5")
        clicar("5")
        assertTrue("PUT avaliacoes/utilizadores/$CONDUTOR" in api.pedidos)
    }

    /** RC27-13: cada botão de 1 a 5 diz a quem e quanto. */
    @Test fun rc2713BotoesDizemAQuemEQuanto() {
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        mostrar { AvaliacoesScreen(ID_VIAGEM, vm) }
        compose.onNodeWithContentDescription("Dar 3 de 5 a Carla").assertExists()
    }

    /** RC27-05 (UC-F009 A1): as seis listas vazias dizem-no; os subtítulos são cabeçalhos. */
    @Test fun rc2705HistoricoVazioDizEmCadaLista() {
        api.historicoResposta = Response.success(historicoComPedidos())
        val vm = HistoricoVm(api) { PASSAGEIRO }
        mostrar { HistoricoScreen({}, vm) }
        compose.onAllNodesWithText(SEM_REGISTOS).assertCountEquals(6)
        compose.onNode(hasText("Avisos") and isHeading()).assertExists()
    }

    /** Achado novo (54): as listas do histórico mostram o conteúdo da notificação e do aviso. */
    @Test fun historicoMostraNotificacoesEAvisos() {
        api.historicoResposta = Response.success(
            daApi(
                "{\"pagina\":1,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":0," +
                    "\"viagensComoPassageiro\":0,\"pedidosEfetuados\":0," +
                    "\"pedidosRecebidos\":0,\"notificacoes\":1,\"avisos\":1}," +
                    "\"viagensComoCondutor\":[],\"viagensComoPassageiro\":[]," +
                    "\"pedidosEfetuados\":[],\"pedidosRecebidos\":[]," +
                    "\"notificacoes\":[{\"id\":\"N1\",\"tipo\":\"PedidoAceite\"," +
                    "\"titulo\":\"Pedido aceite\",\"conteudo\":\"Vais a Braga\"," +
                    "\"criadaEm\":\"2026-11-20T10:00:00Z\",\"lidaEm\":null}]," +
                    "\"avisos\":[{\"id\":\"A1\",\"conteudo\":\"Atraso de 5 min\"," +
                    "\"criadoEm\":\"2026-11-20T11:00:00Z\"}]}"
            )
        )
        val vm = HistoricoVm(api) { PASSAGEIRO }
        mostrar { HistoricoScreen({}, vm) }
        existe("Vais a Braga")
        existe("Atraso de 5 min")
        existe("20/11/2026 às 11:00")
    }

    /** Verdadeiro para um nó marcado como cabeçalho. */
    private fun isHeading() = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    // ---------- Acessibilidade ----------

    /** RC28-15, RC23-21, RC24-13: o TalkBack lê «para» em vez da seta, no detalhe e nos pedidos. */
    @Test fun rc2815SetaLidaComoPara() {
        detalhe()
        compose.onNodeWithContentDescription("Barcelos para Braga").assertExists()
    }

    @Test fun rc2413PedidoDoCondutorSemSeta() {
        api.pendentesResposta = Response.success(listaDaApi<PassageiroDaViagem>(PENDENTE))
        participacoes(CONDUTOR)
        compose.onNodeWithContentDescription("Rua A para destino da viagem").assertExists()
    }

    /** RC28-14: o separador escolhido é «selecionado» e não «desativado»; os outros não. */
    @Test fun rc2814SeparadorEscolhidoESelecionado() {
        mostrar {
            Separador("Pesquisa", true) {}
            Separador("Mensagens", false) {}
        }
        val selecionado = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)
        val desativado = SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled)
        compose.onNode(hasContentDescription("Pesquisa") and selecionado).assertExists()
        compose.onNode(hasContentDescription("Pesquisa") and desativado).assertDoesNotExist()
        compose.onNode(hasText("Mensagens") and selecionado).assertDoesNotExist()
    }

    /** Histórico com uma viagem como condutor no estado `estado`, partida a 01/12/2026 09:30. */
    private fun historicoComUmaViagem(estado: String): PaginaHistorico = daApi(
        "{\"pagina\":1,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":1," +
            "\"viagensComoPassageiro\":0,\"pedidosEfetuados\":0," +
            "\"pedidosRecebidos\":0,\"notificacoes\":0,\"avisos\":0}," +
            "\"viagensComoCondutor\":[{\"id\":\"$ID_VIAGEM\"," +
            "\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
            "\"partidaEm\":\"2026-12-01T09:30:00Z\",\"estado\":\"$estado\"," +
            "\"lugaresOferecidos\":3}],\"viagensComoPassageiro\":[],\"pedidosEfetuados\":[]," +
            "\"pedidosRecebidos\":[],\"notificacoes\":[],\"avisos\":[]}"
    )

    private companion object {
        /** Pedido pendente de `GET /viagens/{id}/pedidos`. */
        const val PENDENTE =
            "[{\"id\":\"R1\",\"passageiroId\":\"P\",\"nome\":\"Paulo\"," +
                "\"recolha\":\"Rua A\",\"destino\":null,\"criadoEm\":\"2099-11-20T10:00:00Z\"}]"

        /** Passageiro aceite de `GET /viagens/{id}/passageiros`. */
        const val ACEITE =
            "[{\"id\":\"R2\",\"passageiroId\":\"Q\",\"nome\":\"Quim\"," +
                "\"recolha\":null,\"destino\":\"Rua B\"}]"
    }
}
