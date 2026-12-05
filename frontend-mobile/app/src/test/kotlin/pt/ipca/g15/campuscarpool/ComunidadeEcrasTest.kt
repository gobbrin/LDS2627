package pt.ipca.g15.campuscarpool

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pt.ipca.g15.campuscarpool.data.remote.AvaliacaoRegistada
import pt.ipca.g15.campuscarpool.data.remote.AvisoDaViagem
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.PaginaHistorico
import pt.ipca.g15.campuscarpool.data.remote.PassageiroDaViagem
import pt.ipca.g15.campuscarpool.data.remote.ResumoAvaliacoes
import pt.ipca.g15.campuscarpool.domain.model.DetalhesViagem
import pt.ipca.g15.campuscarpool.domain.model.ParticipacaoPropria
import pt.ipca.g15.campuscarpool.domain.model.PerfilPublico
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
import pt.ipca.g15.campuscarpool.ui.comunidade.EventosPedido
import pt.ipca.g15.campuscarpool.ui.comunidade.GestaoPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.HistoricoVm
import pt.ipca.g15.campuscarpool.ui.comunidade.MAX_RESUMO_MENSAGEM
import pt.ipca.g15.campuscarpool.ui.comunidade.MensagensScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.MeusPedidosScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.MeusPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.NotificacoesVm
import pt.ipca.g15.campuscarpool.ui.comunidade.ParticipacoesScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PedidoPassageiroVm
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaScreen
import pt.ipca.g15.campuscarpool.ui.comunidade.PesquisaVm
import pt.ipca.g15.campuscarpool.ui.perfil.EstadoPerfilPublico
import pt.ipca.g15.campuscarpool.ui.perfil.PerfilPublicoScreen
import retrofit2.Response

/** Ecrãs S08 com a API falsa. */
@RunWith(RobolectricTestRunner::class)
class ComunidadeEcrasTest {
    @get:Rule val compose = createComposeRule()
    private val api = ComunidadeApiFalsa()

    private fun mostrar(conteudo: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { conteudo() }
            }
        }
        compose.waitForIdle()
    }

    /** Ecrãs com `Pagina`, que já têm deslocamento próprio (não podem ir dentro de outro). */
    private fun mostrarPagina(conteudo: @Composable () -> Unit) {
        compose.setContent { MaterialTheme { conteudo() } }
        compose.waitForIdle()
    }

    private fun clicar(texto: String) {
        compose.onNodeWithText(texto).performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Botão «Confirmar» do diálogo, que fica numa janela própria, sem deslocamento. */
    private fun confirmar() {
        compose.onNodeWithText("Confirmar").performClick()
        compose.waitForIdle()
    }

    private fun existe(texto: String) = compose.onNodeWithText(texto).assertExists()

    /** Detalhe visto por um passageiro com o pedido `R5` pendente (`minhaParticipacao`). */
    private val comPedidoPendente =
        detalheComunidade.copy(minhaParticipacao = ParticipacaoPropria("R5", "Pendente"))

    /** Participações da viagem `viagem` (condutor `C`), vistas por `utilizador`. */
    private fun participacoes(utilizador: String, viagem: DetalhesViagem = detalheComunidade) {
        // Os ViewModels constroem-se fora do conteúdo composable (regra de lint ViewModelConstructorInComposable).
        val gestao = GestaoPedidosVm(api) { utilizador }
        val passageiro = PedidoPassageiroVm(api) { utilizador }
        mostrar {
            ParticipacoesScreen(
                viagem,
                souCondutor = utilizador == CONDUTOR,
                atualizarViagem = {},
                gestao = gestao,
                passageiro = passageiro
            )
        }
    }

    @Test fun condutorNaoVeCancelarNosAceites() {
        api.passageirosResposta = Response.success(
            listaDaApi<PassageiroDaViagem>(
                "[{\"id\":\"R1\",\"passageiroId\":\"P\",\"nome\":\"Paulo\"," +
                    "\"recolha\":\"Rua A\",\"destino\":null}]"
            )
        )
        participacoes(CONDUTOR)
        existe("Rua A → destino da viagem")
        compose.onNodeWithText("Cancelar participação").assertDoesNotExist()
    }

    @Test fun condutorSimulaComMapasEmBaixoEAceitaNaMesma() {
        api.pendentesResposta = Response.success(
            listaDaApi<PassageiroDaViagem>(PENDENTE)
        )
        api.simularResposta = erroDaApi(503, "Serviço de mapas indisponível.")
        participacoes(CONDUTOR)
        clicar("Simular")
        existe(GestaoPedidosVm.SIMULACAO_FALHOU)
        clicar("Aceitar")
        confirmar()
        assertTrue("POST participacoes/R1/aceitar" in api.pedidos)
    }

    @Test fun simulacaoMostraAOrdemComSetasEOMapa() {
        api.pendentesResposta = Response.success(
            listaDaApi<PassageiroDaViagem>(PENDENTE)
        )
        api.simularResposta = Response.success(
            simulacaoDaApi(
                ",\"ordemOriginal\":[\"Barcelos\",\"Braga\"]," +
                    "\"ordemSimulada\":[\"Barcelos\",\"Rua A\",\"Braga\"]",
                ROTA
            )
        )
        participacoes(CONDUTOR)
        clicar("Simular")
        existe("Ordem simulada: Barcelos → Rua A → Braga")
        compose.onNodeWithContentDescription("1. Barcelos (Partida)").assertExists()
    }

    @Test fun passageiroSemPontosVeOErroESemPedido() {
        participacoes(PASSAGEIRO)
        clicar("Enviar pedido")
        existe(PedidoPassageiroVm.SEM_PONTOS)
        assertFalse("POST pedidos" in api.pedidos)
    }

    @Test fun viagemCheiaNaoDeixaSimularNemPedir() {
        // RF-F004-22: a API responderia 409 «Não existem lugares disponíveis nesta viagem.».
        // RC24-11: em vez dos botões desativados, o motivo e nenhum formulário.
        participacoes(PASSAGEIRO, detalheComunidade.copy(lugaresDisponiveis = 0))
        existe("Esta viagem não tem lugares disponíveis.")
        compose.onNodeWithText("Ver o impacto do meu pedido").assertDoesNotExist()
        compose.onNodeWithText("Enviar pedido").assertDoesNotExist()
    }

    @Test fun passageiroVeOImpactoDoPedidoNoMapa() {
        api.simularResposta = Response.success(
            simulacaoDaApi(rota = ROTA)
        )
        participacoes(PASSAGEIRO)
        compose.onNodeWithTag("comunidade-Recolha (opcional)").performTextInput("Rua A")
        clicar("Ver o impacto do meu pedido")
        existe("Desvio: 2,5 km / 4 min")
        compose.onNodeWithContentDescription("1. Barcelos (Partida)").assertExists()
        compose.onNodeWithText("Ordem simulada", substring = true).assertDoesNotExist()
    }

    /** RC24-01 (RF-F004-22): mudar a recolha ou o destino apaga a simulação, como no web. */
    @Test fun rc2401MudarUmPontoApagaASimulacao() {
        participacoes(PASSAGEIRO)
        compose.onNodeWithTag("comunidade-Recolha (opcional)").performTextInput("Maia")
        clicar("Ver o impacto do meu pedido")
        existe("Desvio: 2,5 km / 4 min")
        compose.onNodeWithTag("comunidade-Destino (opcional)").performTextInput("Gaia")
        compose.waitForIdle()
        compose.onNodeWithText("Desvio", substring = true).assertDoesNotExist()

        clicar("Ver o impacto do meu pedido")
        existe("Desvio: 2,5 km / 4 min")
        compose.onNodeWithTag("comunidade-Recolha (opcional)").performTextInput(" Norte")
        compose.waitForIdle()
        compose.onNodeWithText("Desvio", substring = true).assertDoesNotExist()
    }

    @Test fun passageiroCancelaOSeuPedido() {
        participacoes(PASSAGEIRO, comPedidoPendente)
        clicar("Cancelar")
        confirmar()
        assertTrue("POST participacoes/R5/cancelar" in api.pedidos)
        assertFalse(api.pedidos.any { it.startsWith("GET historico") })
    }

    @Test fun cancelarCom409MostraOTextoDaApiEMantemOBotao() {
        api.decidirResposta = erroDaApi(409, NAO_CANCELAVEL)
        participacoes(PASSAGEIRO, comPedidoPendente)
        clicar("Cancelar")
        confirmar()
        existe(NAO_CANCELAVEL)
        // O pedido não foi cancelado: o botão continua disponível.
        existe("Cancelar")
    }

    @Test fun pedidoAceiteDeUmaViagemQueJaPartiuNaoSeCancela() {
        // RF-F004-16: o aceite só se cancela antes da partida (viagem concluída ou já a decorrer).
        val partida = comPedidoPendente.copy(
            partidaEm = "2020-01-01T09:30:00Z",
            estado = "Concluida",
            minhaParticipacao = ParticipacaoPropria("R5", "Aceite")
        )
        participacoes(PASSAGEIRO, partida)
        compose.onNodeWithText("Cancelar").assertDoesNotExist()
        existe("Este pedido aceite já não se pode cancelar: a viagem já partiu.")
    }

    @Test fun pedidoPendenteCancelaSeMesmoDepoisDaPartida() {
        participacoes(PASSAGEIRO, comPedidoPendente.copy(partidaEm = "2020-01-01T09:30:00Z"))
        existe("Cancelar")
    }

    @Test fun depoisDeCancelarOBotaoJaNaoExisteAntesDeReler() {
        // O ecrã de teste não relê a viagem (atualizarViagem vazio): o segundo toque já não existe.
        participacoes(PASSAGEIRO, comPedidoPendente)
        clicar("Cancelar")
        confirmar()
        compose.waitForIdle()
        compose.onNodeWithText("Cancelar").assertDoesNotExist()
        assertEquals(1, api.pedidos.count { it == "POST participacoes/R5/cancelar" })
    }

    /**
     * «Os meus pedidos» com um só pedido no `estado` e na `partidaEm` indicados. Sem
     * `pontoRecolha`, a recolha é a origem da viagem; o destino é sempre o da viagem.
     * `abrirViagem` recebe o id da viagem tocada.
     */
    private fun meusPedidos(
        estado: String,
        partidaEm: String,
        pontoRecolha: String? = null,
        abrirViagem: (String) -> Unit = {}
    ) {
        val recolha = if (pontoRecolha == null) "null" else "\"$pontoRecolha\""
        api.historicoResposta = Response.success(
            historicoComPedidos(
                "{\"id\":\"R1\",\"viagemId\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\"," +
                    "\"destino\":\"Braga\",\"partidaEm\":\"$partidaEm\"," +
                    "\"estado\":\"$estado\",\"pontoRecolha\":$recolha,\"pontoDestino\":null}",
                total = 1
            )
        )
        val vm = MeusPedidosVm(api) { PASSAGEIRO }
        mostrar { MeusPedidosScreen(abrirViagem, vm) }
    }

    /**
     * RC24-02 (UC-F004-06): a linha mostra a data e os pontos, abre a viagem, e o diálogo de
     * cancelar diz o percurso e a data.
     */
    @Test fun rc2402MeusPedidosMostraDataPontosEAbreAViagem() {
        var aberta = ""
        meusPedidos("Pendente", "2099-12-01T09:30:00Z", pontoRecolha = "Rua A") { aberta = it }
        existe("Partida: 01/12/2099 às 09:30")
        existe("Pontos: Rua A → destino da viagem")
        clicar("Abrir viagem")
        assertEquals(ID_VIAGEM, aberta)
        clicar("Cancelar")
        existe(
            "Confirmas que pretendes cancelar o pedido para a viagem Barcelos → Braga " +
                "de 01/12/2099 às 09:30?"
        )
        confirmar()
        assertTrue("POST participacoes/R1/cancelar" in api.pedidos)
    }

    @Test fun meusPedidosSemCancelarNumAceiteDeViagemQueJaPartiu() {
        // RF-F004-16: a viagem de 2020 já partiu (ou foi concluída); a API responderia 409.
        meusPedidos("Aceite", "2020-01-01T09:30:00Z")
        // Desenho A (A3): o percurso em linha com dois nós e o estado num distintivo.
        compose.onNodeWithContentDescription("Origem: Barcelos, destino: Braga").assertExists()
        existe("Aceite")
        compose.onNodeWithText("Cancelar").assertDoesNotExist()
    }

    @Test fun meusPedidosComCancelarNumPendenteMesmoDepoisDaPartida() {
        meusPedidos("Pendente", "2020-01-01T09:30:00Z")
        existe("Cancelar")
    }

    @Test fun meusPedidosComCancelarNumAceiteAntesDaPartida() {
        meusPedidos("Aceite", "2099-12-01T09:30:00Z")
        existe("Cancelar")
    }

    @Test fun meusPedidosSemCancelarNumRejeitado() {
        meusPedidos("Rejeitada", "2099-12-01T09:30:00Z")
        compose.onNodeWithText("Cancelar").assertDoesNotExist()
    }

    @Test fun passageiroComPedidoPendenteNaoVeOFormulario() {
        // Com um pedido ativo nesta viagem a API responderia 409; o pedido vem no detalhe.
        participacoes(PASSAGEIRO, comPedidoPendente)
        compose.onNodeWithText("Enviar pedido").assertDoesNotExist()
        compose.onNodeWithText("Ver o impacto do meu pedido").assertDoesNotExist()
        compose.onNodeWithText("Já tens um pedido pendente", substring = true).assertExists()
        existe("Cancelar")
    }

    @Test fun pesquisaMostraResultadoEAbreODetalhe() {
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{" +
                    "\"id\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2," +
                    "\"condutor\":{\"id\":\"C\",\"nome\":\"Carla\"," +
                    "\"classificacaoMedia\":4.5}}]}"
            )
        )
        var aberta = ""
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({ aberta = it }, {}, vm) }
        compose.onNodeWithTag("comunidade-Origem").performTextInput("Barcelos")
        clicar("Pesquisar")
        existe("1 viagem encontrada")
        existe("Condutor: Carla · Classificação 4,5")
        clicar("Consultar detalhe")
        assertEquals(ID_VIAGEM, aberta)
    }

    /**
     * TSM-025 (M3 da revisão da E3): com a API em falha, a pesquisa mostra só o erro, apaga a
     * lista anterior e mantém o filtro escrito no campo, para repetir com «Pesquisar».
     */
    @Test fun pesquisaComFalhaMantemOFiltroEApagaALista() {
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{" +
                    "\"id\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2}]}"
            )
        )
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, {}, vm) }
        compose.onNodeWithTag("comunidade-Origem").performTextInput("Barcelos")
        clicar("Pesquisar")
        existe("1 viagem encontrada")

        api.pesquisaResposta = erroDaApi(503, "Serviço indisponível.")
        clicar("Pesquisar")
        existe("Serviço indisponível.")
        compose.onNodeWithText("1 viagem encontrada").assertDoesNotExist()
        val campo = compose.onNodeWithTag("comunidade-Origem").fetchSemanticsNode()
        assertEquals("Barcelos", campo.config[SemanticsProperties.EditableText].text)
    }

    /** RC23-02 (RF-F003-03, RF-F003-04): duração, pontos adicionais e perfil do condutor. */
    @Test fun pesquisaMostraDuracaoPontosEAbreOPerfilDoCondutor() {
        api.pesquisaResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"viagens\":[{" +
                    "\"id\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2099-12-01T09:30:00Z\",\"lugaresDisponiveis\":2," +
                    "\"distanciaKm\":21.5,\"duracaoMinutos\":25,\"pontosAdicionais\":1," +
                    "\"condutor\":{\"id\":\"C\",\"nome\":\"Carla\"," +
                    "\"classificacaoMedia\":4.5}}]}"
            )
        )
        var perfil = ""
        val vm = PesquisaVm(api) { PASSAGEIRO }
        mostrar { PesquisaScreen({}, { perfil = it }, vm) }
        clicar("Pesquisar")
        existe("21,5 km · 25 min")
        existe("1 ponto adicional")
        clicar("Perfil de Carla")
        assertEquals("C", perfil)
    }

    /** RC23-03 (RF-F003-06, RF-F003-04): o detalhe mostra os pontos e abre o perfil. */
    @Test fun detalheMostraPontosEAbreOPerfilDoCondutor() {
        api.detalheResposta = Response.success(detalheComunidade.copy(pontosAdicionais = 2))
        var perfil = ""
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, { perfil = it }, vm)
        }
        existe("2 pontos adicionais")
        clicar("Perfil de Carla")
        assertEquals(CONDUTOR, perfil)
    }

    @Test fun detalheMostraCondutorCustoERota() {
        api.rotaResposta = Response.success(daApi(ROTA))
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
        existe("Condutor: Carla · Sem avaliações")
        existe("Custo indicativo: Estimativa de custo indisponível.")
        compose.onNodeWithContentDescription("2. Braga (Destino)").assertExists()
        compose.onNodeWithText("Traçado rodoviário", substring = true).assertExists()
    }

    @Test fun viagemAtivaNaoTemAvaliacoes() {
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
        compose.onNodeWithText("Avaliar participantes").assertDoesNotExist()
    }

    /** Detalhe de `detalheComunidade`, com `minhaParticipacao`, visto por `utilizador`. */
    private fun detalheVistoPor(utilizador: String, meu: ParticipacaoPropria? = null) {
        api.detalheResposta = Response.success(detalheComunidade.copy(minhaParticipacao = meu))
        val vm = DetalheViagemVm(api) { utilizador }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
    }

    @Test fun avisosEscondidosAQuemNaoTemPedido() {
        // RF-F005-06: a API daria 403 a quem não participa.
        detalheVistoPor(PASSAGEIRO)
        compose.onNodeWithText("Avisos da viagem").assertDoesNotExist()
    }

    @Test fun avisosEscondidosComPedidoPendente() {
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Pendente"))
        compose.onNodeWithText("Avisos da viagem").assertDoesNotExist()
    }

    @Test fun avisosVisiveisAoPassageiroAceite() {
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Aceite"))
        existe("Avisos da viagem")
    }

    @Test fun avisosVisiveisAoCondutor() {
        detalheVistoPor(CONDUTOR)
        existe("Avisos da viagem")
    }

    /** Dois passageiros aceites, no formato de `GET viagens/{id}/passageiros`. */
    private val doisAceites = listaDaApi<PassageiroDaViagem>(
        "[{\"id\":null,\"passageiroId\":\"$PASSAGEIRO\",\"nome\":\"Paulo\"," +
            "\"recolha\":\"Rua A\",\"destino\":null}," +
            "{\"id\":null,\"passageiroId\":\"Q\",\"nome\":\"Paula\"," +
            "\"recolha\":null,\"destino\":\"Paredes\"}]"
    )

    @Test fun passageiroAceiteVeOsPassageirosAceitesComOsPontos() {
        // RF-F003-07, P-13: o aceite vê quem vai e onde entra e sai, como no web.
        api.passageirosResposta = Response.success(doisAceites)
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Aceite"))
        existe("Passageiros aceites")
        existe("Rua A → destino da viagem")
        existe("origem da viagem → Paredes")
        assertTrue("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun pedidoPendenteNaoVeNemPedeOsPassageiros() {
        api.passageirosResposta = Response.success(doisAceites)
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Pendente"))
        compose.onNodeWithText("Passageiros aceites").assertDoesNotExist()
        assertFalse("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun semPedidoNaoVeNemPedeOsPassageiros() {
        api.passageirosResposta = Response.success(doisAceites)
        detalheVistoPor(PASSAGEIRO)
        compose.onNodeWithText("Passageiros aceites").assertDoesNotExist()
        assertFalse("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun condutorNaoVeOsPassageirosRepetidosNoDetalhe() {
        // O condutor vê-os em «Pedir ou gerir participação» (PedidosDoCondutor), não duas vezes.
        api.passageirosResposta = Response.success(doisAceites)
        detalheVistoPor(CONDUTOR)
        compose.onNodeWithText("Rua A → destino da viagem").assertDoesNotExist()
        assertFalse("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun eventoDoHubMostraOsPassageirosQuandoOPedidoEAceite() {
        api.passageirosResposta = Response.success(doisAceites)
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Pendente"))
        compose.onNodeWithText("Passageiros aceites").assertDoesNotExist()
        // O condutor aceitou: o detalhe relido traz o pedido aceite e a lista aparece.
        api.detalheResposta = Response.success(
            detalheComunidade.copy(minhaParticipacao = ParticipacaoPropria("R5", "Aceite"))
        )
        EventosPedido.alteracoes.tryEmit(Unit)
        compose.waitForIdle()
        existe("origem da viagem → Paredes")
    }

    @Test fun passageirosRecusadosMostramOErroEMantemODetalhe() {
        api.passageirosResposta = erroDaApi(403, "Sem permissão para consultar.")
        detalheVistoPor(PASSAGEIRO, ParticipacaoPropria("R5", "Aceite"))
        existe("Sem permissão para consultar.")
        compose.onNodeWithText("Passageiros aceites").assertDoesNotExist()
        existe("Barcelos → Braga")
    }

    @Test fun viagemConcluidaSemParticiparNaoTemAvaliacoes() {
        // Aberta da pesquisa por quem não participou: sem minhaParticipacao, nem se pede a lista.
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
        compose.onNodeWithText("Avaliar participantes").assertDoesNotExist()
        assertFalse("GET viagens/$ID_VIAGEM/passageiros" in api.pedidos)
    }

    @Test fun viagemConcluidaComPassageiroAceiteTemAvaliacoes() {
        api.detalheResposta = Response.success(
            detalheComunidade.copy(
                estado = "Concluida",
                minhaParticipacao = ParticipacaoPropria("R5", "Aceite")
            )
        )
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
        existe("Avaliar participantes")
    }

    @Test fun eventoDoHubReleODetalheEARota() {
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm)
        }
        compose.onNodeWithText("Ativa · 2 lugares disponíveis", substring = true).assertExists()
        // Um pedido foi aceite: a viagem tem menos um lugar e a rota passa a ter traçado.
        api.detalheResposta = Response.success(detalheComunidade.copy(lugaresDisponiveis = 1))
        api.rotaResposta = Response.success(daApi(ROTA))
        EventosPedido.alteracoes.tryEmit(Unit)
        compose.waitForIdle()
        assertEquals(2, api.pedidos.count { it == "GET viagens/$ID_VIAGEM" })
        assertEquals(2, api.pedidos.count { it == "GET rotas/viagens/$ID_VIAGEM" })
        // O1 (68): com um só lugar, o singular, como no web.
        compose.onNodeWithText("Ativa · 1 lugar disponível", substring = true).assertExists()
        compose.onNodeWithContentDescription("2. Braga (Destino)").assertExists()
    }

    @Test fun viagemConcluidaPermiteAvaliarOCondutor() {
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        mostrar { AvaliacoesScreen(ID_VIAGEM, vm) }
        existe("Carla")
        existe("Ainda não avaliaste.")
        clicar("4")
        assertTrue("POST avaliacoes" in api.pedidos)
        existe("A tua avaliação: 4 de 5")
    }

    @Test fun historicoMostraOsPedidosEAbreAViagem() {
        api.historicoResposta = Response.success(
            historicoComPedidos(
                "{\"id\":\"R1\",\"viagemId\":\"$ID_VIAGEM\",\"origem\":\"Barcelos\"," +
                    "\"destino\":\"Braga\",\"partidaEm\":\"2026-11-01T09:30:00Z\"," +
                    "\"estado\":\"Aceite\",\"pontoRecolha\":\"Rua A\",\"pontoDestino\":null}",
                total = 1
            )
        )
        var aberta = ""
        val vm = HistoricoVm(api) { PASSAGEIRO }
        mostrar { HistoricoScreen({ aberta = it }, vm) }
        existe("Barcelos → Braga · Aceite")
        existe("Rua A → destino da viagem")
        clicar("Abrir viagem")
        assertEquals(ID_VIAGEM, aberta)
    }

    /** RC27-01: uma viagem como passageiro mostra o estado da participação (RF-F009-03). */
    @Test fun rc2701HistoricoMostraOEstadoDaParticipacao() {
        api.historicoResposta = Response.success(
            daApi<PaginaHistorico>(
                "{\"pagina\":1,\"tamanho\":20,\"totais\":{\"viagensComoCondutor\":0," +
                    "\"viagensComoPassageiro\":1,\"pedidosEfetuados\":0," +
                    "\"pedidosRecebidos\":0,\"notificacoes\":0,\"avisos\":0}," +
                    "\"viagensComoCondutor\":[]," +
                    "\"viagensComoPassageiro\":[{\"id\":\"$ID_VIAGEM\"," +
                    "\"origem\":\"Barcelos\",\"destino\":\"Braga\"," +
                    "\"partidaEm\":\"2026-12-01T09:30:00Z\",\"estado\":\"Ativa\"," +
                    "\"lugaresOferecidos\":null,\"participacaoId\":\"P1\"," +
                    "\"estadoParticipacao\":\"Cancelada\"}],\"pedidosEfetuados\":[]," +
                    "\"pedidosRecebidos\":[],\"notificacoes\":[],\"avisos\":[]}"
            )
        )
        val vm = HistoricoVm(api) { PASSAGEIRO }
        mostrar { HistoricoScreen({}, vm) }
        existe("Barcelos → Braga")
        existe("Participação: Cancelada")
    }

    /** RC27-D1: no perfil de outra pessoa, mostra a avaliação dada, altera-a e atualiza a média. */
    @Test fun rc27d1PerfilMostraEAlteraAAvaliacaoEAtualizaONumero() {
        api.minhaAvaliacaoResposta = Response.success(AvaliacaoRegistada(3, "2026-11-20T10:00:00Z"))
        api.resumoResposta = Response.success(ResumoAvaliacoes(4.5, 2))
        val perfil = PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), 3.0, 1)
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        mostrarPagina { PerfilPublicoScreen(EstadoPerfilPublico(perfil = perfil), {}, {}, vm) }
        existe("A tua avaliação: 3 de 5")
        compose.onNodeWithText("(1 avaliação)", substring = true).assertExists()
        clicar("5")
        assertTrue("PUT avaliacoes/utilizadores/$CONDUTOR" in api.pedidos)
        existe("A tua avaliação: 5 de 5")
        compose.onNodeWithText("(2 avaliações)", substring = true).assertExists()
    }

    /** RC27-D1: sem viagem concluída em comum, explica e não mostra os botões de 1 a 5. */
    @Test fun rc27d1PerfilSemViagemEmComumNaoMostraBotoes() {
        val perfil = PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), null, 0)
        val vm = AvaliacaoPerfilVm(api) { PASSAGEIRO }
        mostrarPagina { PerfilPublicoScreen(EstadoPerfilPublico(perfil = perfil), {}, {}, vm) }
        existe("Só podes avaliar esta pessoa depois de viajarem juntos.")
        compose.onNodeWithText("3").assertDoesNotExist()
    }

    /** RC27-D1: no próprio perfil não há bloco de avaliação nem pedidos às avaliações. */
    @Test fun rc27d1ProprioPerfilNaoMostraAAvaliacao() {
        val perfil = PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), null, 0)
        val vm = AvaliacaoPerfilVm(api) { CONDUTOR }
        mostrarPagina { PerfilPublicoScreen(EstadoPerfilPublico(perfil = perfil), {}, {}, vm) }
        compose.onNodeWithText("A tua avaliação").assertDoesNotExist()
        assertFalse(api.pedidos.any { it.startsWith("GET avaliacoes") })
    }

    @Test fun passageiroContactaOCondutorPeloDetalhe() {
        var conversa: Pair<String, String>? = null
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(
                ID_VIAGEM,
                {},
                { id, nome -> conversa = id to nome },
                {},
                vm
            )
        }
        clicar("Contactar condutor")
        assertEquals(CONDUTOR to "Carla", conversa)
    }

    @Test fun conversasAbremADaPessoaEscolhida() {
        api.conversasResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"conversas\":[" +
                    "{\"outroUtilizadorId\":\"$CONDUTOR\",\"outroUtilizadorNome\":\"Carla\"," +
                    "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"Olá\"," +
                    "\"ultimaMensagemEm\":\"2026-11-20T10:00:00Z\"}]}"
            )
        )
        var aberta = ""
        val vm = ConversasVm(api) { PASSAGEIRO }
        mostrar { MensagensScreen({ id, _ -> aberta = id }, vm) }
        clicar("Carla · 20/11/2026 às 10:00\nOlá")
        assertEquals(CONDUTOR, aberta)
        compose.onNodeWithText("Mais conversas").assertDoesNotExist()
    }

    /** RC25-D1: a entrada mostra a data da última mensagem e só o início de um texto longo. */
    @Test fun rc25d1ConversaMostraADataEOTextoCortado() {
        val longa = "a".repeat(1000)
        api.conversasResposta = Response.success(
            daApi(
                "{\"total\":1,\"pagina\":1,\"tamanho\":20,\"conversas\":[" +
                    "{\"outroUtilizadorId\":\"$CONDUTOR\",\"outroUtilizadorNome\":\"Carla\"," +
                    "\"ultimaMensagemId\":\"M1\",\"ultimaMensagem\":\"$longa\"," +
                    "\"ultimaMensagemEm\":\"2026-11-21T15:30:00Z\"}]}"
            )
        )
        val vm = ConversasVm(api) { PASSAGEIRO }
        mostrar { MensagensScreen({ _, _ -> }, vm) }
        val esperado = "Carla · 21/11/2026 às 15:30\n" + "a".repeat(MAX_RESUMO_MENSAGEM) + "…"
        existe(esperado)
    }

    /** RC25-01: no perfil de outra pessoa, «Enviar mensagem» abre a conversa com ela. */
    @Test fun rc2501PerfilPublicoEnviaMensagem() {
        var conversa: Pair<String, String>? = null
        val perfil = PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), null, 0)
        mostrarPagina {
            PerfilPublicoScreen(
                EstadoPerfilPublico(perfil = perfil),
                {},
                {},
                enviarMensagem = { id, nome -> conversa = id to nome }
            )
        }
        clicar("Enviar mensagem")
        assertEquals(CONDUTOR to "Carla", conversa)
    }

    /** RC25-01: sem `enviarMensagem` (o próprio perfil) não há o botão. */
    @Test fun rc2501PerfilSemEnviarMensagemNaoMostraOBotao() {
        val perfil = PerfilPublico(CONDUTOR, "Carla", null, null, emptyList(), null, 0)
        mostrarPagina { PerfilPublicoScreen(EstadoPerfilPublico(perfil = perfil), {}, {}) }
        compose.onNodeWithText("Enviar mensagem").assertDoesNotExist()
    }

    /** RC25-01: o passageiro aceite abre o perfil de outro a partir do nome, no detalhe. */
    @Test fun rc2501PassageiroAceiteAbreOPerfilDeOutroPeloNome() {
        var perfil = ""
        api.passageirosResposta = Response.success(doisAceites)
        api.detalheResposta = Response.success(
            detalheComunidade.copy(minhaParticipacao = ParticipacaoPropria("R5", "Aceite"))
        )
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina {
            DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, { perfil = it }, vm)
        }
        // As listas já não têm um botão de mensagem por pessoa.
        compose.onNodeWithText("Enviar mensagem a Paula").assertDoesNotExist()
        clicar("Paula")
        assertEquals("Q", perfil)
    }

    /** RC25-01: o condutor abre o perfil de um passageiro aceite a partir do nome. */
    @Test fun rc2501CondutorAbreOPerfilDeUmPassageiroAceite() {
        var perfil = ""
        api.passageirosResposta = Response.success(doisAceites)
        val gestao = GestaoPedidosVm(api) { CONDUTOR }
        val passageiro = PedidoPassageiroVm(api) { CONDUTOR }
        mostrar {
            ParticipacoesScreen(
                detalheComunidade,
                souCondutor = true,
                atualizarViagem = {},
                abrirPerfil = { perfil = it },
                gestao = gestao,
                passageiro = passageiro
            )
        }
        compose.onNodeWithText("Enviar mensagem a Paula").assertDoesNotExist()
        clicar("Paula")
        assertEquals("Q", perfil)
    }

    @Test fun conversaMostraMensagensEEnvia() {
        api.mensagensResposta = Response.success(
            listaDaApi<MensagemIndividual>(
                "[{\"id\":\"M1\",\"remetenteId\":\"$CONDUTOR\"," +
                    "\"destinatarioId\":\"$PASSAGEIRO\",\"conteudo\":\"Olá\"," +
                    "\"enviadoEm\":\"2026-11-20T10:00:00Z\"}]"
            )
        )
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina {
            ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false)
        }
        assertTrue("GET mensagens/conversa/$CONDUTOR" in api.pedidos)
        existe("20/11/2026 às 10:00")
        compose.onNodeWithText("Mensagem").performTextInput("Até já")
        clicar("Enviar")
        assertEquals("Até já", api.corpos.last().get("conteudo").asString)
    }

    @Test fun conversaSemNomeLeONomeDoPerfilPublico() {
        // «Abrir conversa» nas notificações não sabe o nome; o web lê o perfil público.
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina {
            ConversaScreen(CONDUTOR, "", {}, vm, polling = false)
        }
        assertTrue("GET utilizadores/$CONDUTOR" in api.pedidos)
        existe("Conversa com Carla")
    }

    @Test fun conversaComNomeNaoPedeOPerfil() {
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina {
            ConversaScreen(CONDUTOR, "Rui", {}, vm, polling = false)
        }
        assertFalse("GET utilizadores/$CONDUTOR" in api.pedidos)
        existe("Conversa com Rui")
    }

    @Test fun condutorPublicaAviso() {
        api.avisosResposta = Response.success(
            listaDaApi<AvisoDaViagem>(
                "[{\"id\":\"A1\",\"conteudo\":\"Atraso de 5 min\"," +
                    "\"criadoEm\":\"2026-11-20T10:00:00Z\"}]"
            )
        )
        val vm = AvisosVm(api) { CONDUTOR }
        mostrar { AvisosScreen(ID_VIAGEM, true, true, vm) }
        existe("Atraso de 5 min")
        compose.onNodeWithText("Aviso aos passageiros aceites").performTextInput("Parto já")
        clicar("Publicar")
        assertEquals(setOf("conteudo"), api.corpos.single().keySet())
    }

    /** RC25-D2: numa viagem que já não está ativa, o condutor lê os avisos mas não publica. */
    @Test fun rc25d2CondutorSemCampoDeAvisoEmViagemNaoAtiva() {
        api.avisosResposta = Response.success(
            listaDaApi<AvisoDaViagem>(
                "[{\"id\":\"A1\",\"conteudo\":\"Atraso de 5 min\"," +
                    "\"criadoEm\":\"2026-11-20T10:00:00Z\"}]"
            )
        )
        val vm = AvisosVm(api) { CONDUTOR }
        mostrar { AvisosScreen(ID_VIAGEM, true, false, vm) }
        existe("Atraso de 5 min")
        existe("Só se publicam avisos em viagens ativas.")
        compose.onNodeWithText("Aviso aos passageiros aceites").assertDoesNotExist()
        compose.onNodeWithText("Publicar").assertDoesNotExist()
    }

    /** RC25-D2: a explicação é só para o condutor; o passageiro vê apenas a lista. */
    @Test fun rc25d2PassageiroNaoVeAExplicacao() {
        val vm = AvisosVm(api) { PASSAGEIRO }
        mostrar { AvisosScreen(ID_VIAGEM, false, false, vm) }
        compose.onNodeWithText("Só se publicam avisos", substring = true).assertDoesNotExist()
    }

    @Test fun notificacoesMarcamComoLidasEGeremOPush() {
        api.notificacoesResposta = Response.success(
            daApi(
                "{\"itens\":[{\"id\":\"N1\",\"viagemId\":\"$ID_VIAGEM\"," +
                    "\"tipo\":\"PedidoAceite\",\"titulo\":\"Pedido aceite\"," +
                    "\"conteudo\":\"Ok\",\"criadaEm\":\"2026-11-20T10:00:00Z\"," +
                    "\"lidaEm\":null}],\"pagina\":1,\"naoLidas\":1,\"totalPaginas\":2}"
            )
        )
        var desativou = false
        var viagemAberta = ""
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            NotificacoesScreen(
                { viagemAberta = it },
                { _, _ -> },
                vm,
                ativarPush = {},
                desativarPush = { desativou = true },
                pushAtivo = { !desativou }
            )
        }
        existe("1 por ler")
        clicar("Abrir viagem")
        assertEquals(ID_VIAGEM, viagemAberta)
        clicar("Marcar como lida")
        assertTrue("PUT notificacoes/N1/ler" in api.pedidos)
        clicar("Seguinte")
        assertTrue("GET notificacoes?pagina=2&tamanhoPagina=20" in api.pedidos)
        clicar("Marcar todas como lidas")
        assertTrue("PUT notificacoes/ler-todas" in api.pedidos)
        clicar("Desativar push")
        assertTrue(desativou)
    }

    /** Caixa com uma só notificação `N1` (aceite, com viagem), lida ou por ler. */
    private fun caixaComUmaNotificacao(lidaEm: String?) {
        val lida = if (lidaEm == null) "null" else "\"$lidaEm\""
        api.notificacoesResposta = Response.success(
            daApi(
                "{\"itens\":[{\"id\":\"N1\",\"viagemId\":\"$ID_VIAGEM\"," +
                    "\"tipo\":\"PedidoAceite\",\"titulo\":\"Pedido aceite\"," +
                    "\"conteudo\":\"Ok\",\"criadaEm\":\"2026-11-20T10:00:00Z\"," +
                    "\"lidaEm\":$lida}],\"pagina\":1,\"naoLidas\":0,\"totalPaginas\":1}"
            )
        )
    }

    @Test fun abrirUmaNotificacaoPorLerMarcaALida() {
        // RC26-01 (UC-F006-01, passo 4): abrir o objeto marca a notificação como lida.
        caixaComUmaNotificacao(lidaEm = null)
        var viagemAberta = ""
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            NotificacoesScreen({ viagemAberta = it }, { _, _ -> }, vm, {}, {}, { false })
        }
        clicar("Abrir viagem")
        assertEquals(ID_VIAGEM, viagemAberta)
        assertEquals(listOf("PUT notificacoes/N1/ler"), api.pedidos.filter { it.startsWith("PUT") })
        // Depois de marcar, a caixa volta a ser lida (a 1.ª leitura foi ao abrir o ecrã).
        assertEquals(2, api.pedidos.count { it.startsWith("GET notificacoes") })
    }

    @Test fun abrirUmaNotificacaoJaLidaNaoVoltaAMarcar() {
        caixaComUmaNotificacao(lidaEm = "2026-11-20T11:00:00Z")
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar { NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { false }) }
        clicar("Abrir viagem")
        assertTrue(api.pedidos.none { it.startsWith("PUT") })
    }

    @Test fun eventoDoHubComUmaLeituraEmCursoReleACaixa() {
        api.notificacoesResposta = Response.success(
            daApi(
                "{\"itens\":[{\"id\":\"N1\",\"viagemId\":null,\"tipo\":\"PedidoAceite\"," +
                    "\"titulo\":\"Pedido aceite\",\"conteudo\":\"Ok\"," +
                    "\"criadaEm\":\"2026-11-20T10:00:00Z\",\"lidaEm\":null}]," +
                    "\"pagina\":1,\"naoLidas\":1,\"totalPaginas\":1}"
            )
        )
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar {
            NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { false })
        }
        // «Marcar como lida» fica à espera; entretanto chega um evento do hub.
        api.esperaAoLer = CompletableDeferred()
        clicar("Marcar como lida")
        EventosPedido.alteracoes.tryEmit(Unit)
        compose.waitForIdle()
        assertEquals(2, api.pedidos.count { it.startsWith("GET notificacoes") })
        api.esperaAoLer?.complete(Unit)
        compose.waitForIdle()
    }

    // RC28-12: os títulos dos ecrãs de comunidade são cabeçalhos para o TalkBack.

    private val cabecalho = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    /** Região viva com o modo `modo` (assertiva para erros, educada para avisos). */
    private fun regiaoViva(modo: LiveRegionMode) =
        SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, modo)

    /** Confirma que `titulo` é um cabeçalho (o TalkBack chega lá a navegar por cabeçalhos). */
    private fun eCabecalho(titulo: String) {
        compose.onNodeWithText(titulo).assert(cabecalho)
    }

    @Test fun rc2812HistoricoTemCabecalho() {
        val vm = HistoricoVm(api) { PASSAGEIRO }
        mostrar { HistoricoScreen({}, vm) }
        eCabecalho("Histórico")
    }

    @Test fun rc2812NotificacoesTemCabecalho() {
        val vm = NotificacoesVm(api) { PASSAGEIRO }
        mostrar { NotificacoesScreen({}, { _, _ -> }, vm, {}, {}, { false }) }
        eCabecalho("Notificações")
    }

    @Test fun rc2812MensagensEOsMeusPedidosTemCabecalho() {
        val conversas = ConversasVm(api) { PASSAGEIRO }
        val pedidos = MeusPedidosVm(api) { PASSAGEIRO }
        mostrar {
            MensagensScreen({ _, _ -> }, conversas)
            MeusPedidosScreen({}, pedidos)
        }
        eCabecalho("Mensagens individuais")
        eCabecalho("Os meus pedidos")
    }

    @Test fun rc2812ParticipacoesTemCabecalho() {
        participacoes(CONDUTOR)
        eCabecalho("Participações")
    }

    @Test fun rc2812AvisosEAvaliacoesTemCabecalho() {
        val avisos = AvisosVm(api) { CONDUTOR }
        val avaliacoes = AvaliacoesVm(api) { PASSAGEIRO }
        mostrar {
            AvisosScreen(ID_VIAGEM, true, true, avisos)
            AvaliacoesScreen(ID_VIAGEM, avaliacoes)
        }
        eCabecalho("Avisos da viagem")
        eCabecalho("Avaliar participantes")
    }

    @Test fun rc2812ConversaTemCabecalho() {
        val vm = ConversaVm(api) { PASSAGEIRO }
        mostrarPagina { ConversaScreen(CONDUTOR, "Carla", {}, vm, polling = false) }
        eCabecalho("Conversa com Carla")
    }

    @Test fun rc2812DetalheTemOTituloEARotaComoCabecalhos() {
        val vm = DetalheViagemVm(api) { PASSAGEIRO }
        mostrarPagina { DetalheViagemScreen(ID_VIAGEM, {}, { _, _ -> }, {}, vm) }
        eCabecalho("Detalhe da viagem")
        eCabecalho("Barcelos → Braga")
    }

    // RC28-13: o erro e o aviso do ViewModel (`Estado`) são lidos pelo TalkBack sem os procurar.

    @Test fun rc2813ErroDaApiEAnunciadoDeImediato() {
        api.decidirResposta = erroDaApi(409, NAO_CANCELAVEL)
        participacoes(PASSAGEIRO, comPedidoPendente)
        clicar("Cancelar")
        confirmar()
        compose.onNode(
            hasText(NAO_CANCELAVEL) and regiaoViva(LiveRegionMode.Assertive),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test fun rc2813AvisoEAnunciadoSemInterromper() {
        api.detalheResposta = Response.success(detalheComunidade.copy(estado = "Concluida"))
        val vm = AvaliacoesVm(api) { PASSAGEIRO }
        mostrar { AvaliacoesScreen(ID_VIAGEM, vm) }
        clicar("4")
        compose.onNode(
            hasText(AvaliacoesVm.AVALIACAO_GUARDADA) and regiaoViva(LiveRegionMode.Polite),
            useUnmergedTree = true
        ).assertExists()
    }

    private companion object {
        /** Pedido pendente de `GET /viagens/{id}/pedidos`. */
        const val PENDENTE =
            "[{\"id\":\"R1\",\"passageiroId\":\"P\",\"nome\":\"Paulo\"," +
                "\"recolha\":\"Rua A\",\"destino\":null}]"

        /** Rota no formato de `GET /rotas/viagens/{id}` (I112). */
        const val ROTA =
            "{\"pontosOrdenados\":[" +
                "{\"ordem\":0,\"tipo\":\"Origem\",\"local\":\"Barcelos\"," +
                "\"latitude\":41.53,\"longitude\":-8.61}," +
                "{\"ordem\":1,\"tipo\":\"DestinoViagem\",\"local\":\"Braga\"," +
                "\"latitude\":41.55,\"longitude\":-8.42}]," +
                "\"geometria\":[[41.53,-8.61],[41.55,-8.42]],\"geometriaAproximada\":false}"
    }
}
