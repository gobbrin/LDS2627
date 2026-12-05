package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.ui.comunidade.GestaoPedidosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.dataPt
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDaSimulacao

/**
 * Testes de sistema de F004 do lado do condutor (simular, aceitar e rejeitar pedidos) no
 * emulador, contra a API real do anfitrião de teste: TSM-031, 032, 036, 037, 039 e 040. O
 * passageiro age pela API (outro dispositivo); o condutor usa a app.
 */
@RunWith(AndroidJUnit4::class)
class F004DecisoesTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-031 — Simular impacto de aceitar um pedido (RF-F004-09; RF-F008-06). A simulação mostra
     * a distância e a duração originais, simuladas e o desvio (os valores da API) e o mapa, sem
     * custo; o pedido continua pendente e os lugares não mudam.
     */
    @Test fun tsm031SimularImpactoDeAceitarUmPedido() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        val pedido = Viagens.pedir(
            passageiro,
            viagem,
            recolha = "Maia ${viagem.sufixo}",
            destino = "Famalicão ${viagem.sufixo}"
        )
        val lugaresAntes = Participacoes.lugares(condutor, viagem.id)
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTextoQueContem(passageiro.nome)

        compose.tocar("Simular")

        compose.esperarTexto("A simulação não altera a viagem.")
        val esperada = JSONObject(
            Participacoes.simularComoCondutor(condutor, viagem.id, pedido).corpo
        )
        for (linha in linhasDaSimulacao(esperada)) compose.esperarTexto(linha)
        // O mapa da simulação junta-se ao da viagem; nenhum custo na simulação (só o do detalhe).
        assertTrue(compose.mapaDesenhado().linhas.size >= 2)
        assertEquals(1, compose.contar(hasText("Custo indicativo:", substring = true)))
        compose.onNode(hasText("Aceitar") and hasClickAction()).assertIsEnabled()

        assertEquals(
            listOf(passageiro.id),
            Participacoes.idsDosPassageiros(Participacoes.pendentes(condutor, viagem.id))
        )
        assertEquals(lugaresAntes, Participacoes.lugares(condutor, viagem.id))
    }

    /**
     * TSM-032 — Simulação sem permissão ou serviço de mapas (RF-F004-09; RF-F008-12). Quem não é o
     * condutor não vê a ação nem os pedidos alheios (a API recusa); com os mapas em falha, o
     * condutor vê o erro e «Não foi possível simular; podes decidir na mesma.», e nada é aceite.
     */
    @Test fun tsm032SimulacaoSemPermissaoOuServicoDeMapas() {
        val condutor = Contas.criarContaConfirmada("CD")
        val pb = Contas.criarContaConfirmada("PB")
        val outra = Contas.criarContaConfirmada("T3")
        val viagem = Viagens.criar(condutor)
        val pedido = Viagens.pedir(pb, viagem)

        // 1. Conta A, que não é a condutora: o formulário do passageiro, sem pedidos nem simular.
        compose.iniciarSessao(outra)
        compose.abrirParticipacaoPelaPesquisa(viagem)
        compose.esperarTexto("Enviar pedido")
        assertFalse(compose.haTexto("Simular"))
        assertFalse(compose.haTexto("Pedidos pendentes"))
        assertFalse(compose.haTextoQueContem(pb.nome))
        val recusa = Participacoes.simularComoCondutor(outra, viagem.id, pedido)
        assertEquals(403, recusa.codigo)

        // 2. O condutor, com os mapas em falha só para ele.
        compose.trocarDeConta(condutor)
        compose.abrirGestaoDePedidos(viagem)
        AnfitriaoDeTeste.falharMapas(condutor.id, true)
        try {
            val esperado = erroDe(Participacoes.simularComoCondutor(condutor, viagem.id, pedido))
            compose.tocar("Simular")
            compose.esperarTexto(GestaoPedidosVm.SIMULACAO_FALHOU)
            compose.esperarTexto(esperado)
        } finally {
            AnfitriaoDeTeste.falharMapas(condutor.id, false)
        }

        assertEquals(
            listOf(pb.id),
            Participacoes.idsDosPassageiros(Participacoes.pendentes(condutor, viagem.id))
        )
        assertEquals(0, Participacoes.aceites(condutor, viagem.id).length())
    }

    /**
     * TSM-036 — Condutor consulta e aceita pedido pendente (RF-F004-08, 10, 11). O pedido mostra
     * a data e o perfil de quem pediu; «Aceitar» só depois de simular; a confirmação diz de quem é
     * o pedido; aceite, sai dos pendentes, ocupa um lugar e entra na rota.
     */
    @Test fun tsm036CondutorConsultaEAceitaPedidoPendente() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor, lugares = 2)
        val pedido = Viagens.pedir(passageiro, viagem)
        val criadoEm = Participacoes.pendentes(condutor, viagem.id).getJSONObject(0)
            .getString("criadoEm")
        val pontosAntes = pontosDaRota(condutor, viagem)
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)

        // Antes de decidir: perfil e data do pedido; «Aceitar» inativo sem simular.
        compose.esperarTexto(passageiro.nome)
        compose.esperarTexto("Pedido em ${dataPt(criadoEm)}")
        compose.onNode(hasText("Aceitar") and hasClickAction()).assertIsNotEnabled()

        compose.tocar("Simular")
        compose.esperarTexto("A simulação não altera a viagem.")
        compose.tocar("Aceitar")
        compose.esperarTexto("Confirmas que pretendes aceitar o pedido de ${passageiro.nome}?")
        compose.tocar("Confirmar")

        compose.esperarTexto("Não há pedidos por decidir.")
        compose.esperarTextoQueContem("1 lugar disponível")
        assertEquals("Aceite", Participacoes.estadoDoPedido(passageiro, pedido))
        assertEquals(0, Participacoes.pendentes(condutor, viagem.id).length())
        assertEquals(
            listOf(passageiro.id),
            Participacoes.idsDosPassageiros(Participacoes.aceites(condutor, viagem.id))
        )
        assertEquals(1, Participacoes.lugares(condutor, viagem.id))
        // A rota passa a ter a recolha do passageiro.
        val pontosDepois = pontosDaRota(condutor, viagem)
        assertTrue("A rota não mudou ($pontosAntes, $pontosDepois).", pontosDepois > pontosAntes)
    }

    /**
     * TSM-037 — Rejeitar pedido pendente sem ocupar lugar (RF-F004-12). Depois da confirmação, o
     * pedido fica «Rejeitada» e os lugares não mudam; outro utilizador não consegue rejeitar.
     */
    @Test fun tsm037RejeitarPedidoPendenteSemOcuparLugar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val outro = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        val pedido = Viagens.pedir(passageiro, viagem)
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTexto(passageiro.nome)

        compose.tocar("Rejeitar")
        compose.esperarTexto("Confirmas que pretendes rejeitar o pedido de ${passageiro.nome}?")
        compose.tocar("Confirmar")

        compose.esperarTexto("Não há pedidos por decidir.")
        assertEquals("Rejeitada", Participacoes.estadoDoPedido(passageiro, pedido))
        assertEquals(viagem.lugares, Participacoes.lugares(condutor, viagem.id))
        assertEquals(0, Participacoes.aceites(condutor, viagem.id).length())

        // Outro utilizador (não condutor) não rejeita o pedido de PB.
        val pedidoDoOutro = Viagens.pedir(outro, viagem, recolha = "Trofa ${viagem.sufixo}")
        val recusa = Participacoes.tentarDecidir(passageiro, pedidoDoOutro, "rejeitar")
        assertTrue("Rejeição alheia deu ${recusa.codigo}.", recusa.codigo in setOf(403, 404))
        assertEquals("Pendente", Participacoes.estadoDoPedido(outro, pedidoDoOutro))
    }

    /**
     * TSM-039 — Não aceitar pedido com viagem lotada (RF-F004-11). Com PA e PB pendentes e um só
     * lugar, o condutor simula o pedido de PA; entretanto PB é aceite (noutro dispositivo) e a
     * viagem fica cheia. «Aceitar» é recusado com o motivo e PA continua pendente.
     */
    @Test fun tsm039NaoAceitarPedidoComViagemLotada() {
        val condutor = Contas.criarContaConfirmada("CD")
        val pa = Contas.criarContaConfirmada("PA")
        val pb = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor, lugares = 1)
        val pedidoPa = Viagens.pedir(pa, viagem)
        val pedidoPb = Viagens.pedir(pb, viagem, recolha = "Trofa ${viagem.sufixo}")
        // Os cartões aparecem pela ordem da API; o de PA é o da posição dele nessa lista.
        val posicaoPa = Participacoes.idsDosPassageiros(
            Participacoes.pendentes(condutor, viagem.id)
        ).indexOf(pa.id)
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTexto(pa.nome)
        compose.esperarTexto(pb.nome)
        compose.tocarNoEnesimo("Simular", posicaoPa)
        compose.esperarTexto("A simulação não altera a viagem.")

        // Noutro dispositivo: o condutor aceita PB; o único lugar fica ocupado.
        Viagens.decidir(condutor, pedidoPb, "aceitar")
        val motivo = erroDe(Participacoes.tentarDecidir(condutor, pedidoPa, "aceitar"))
        // Só o «Aceitar» do pedido simulado (o de PA) está ativo.
        compose.tocarNoAtivo("Aceitar")
        compose.tocar("Confirmar")

        compose.esperarTexto(motivo)
        assertEquals("Pendente", Participacoes.estadoDoPedido(pa, pedidoPa))
        assertEquals(
            listOf(pb.id),
            Participacoes.idsDosPassageiros(Participacoes.aceites(condutor, viagem.id))
        )
        assertEquals(0, Participacoes.lugares(condutor, viagem.id))
    }

    /**
     * TSM-040 — Dupla decisão e atualização de estado (RF-F004-10, 12; RNF-FIA-01). Com o pedido
     * pendente no ecrã do condutor, outra sessão do condutor aceita-o pela API (o aviso
     * `PedidoAceite` do hub vai só para o passageiro, por isso o ecrã não muda sozinho). Rejeitar
     * na app encontra o conflito: a API responde 409, a app mostra a mensagem e relê as listas,
     * que passam a mostrar o passageiro aceite. O estado final é um só e coerente com os lugares.
     * A variante concorrente (duas decisões ao mesmo tempo, com SQL Server) fica para a E4.
     */
    @Test fun tsm040DuplaDecisaoConcorrente() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        val pedido = Viagens.pedir(passageiro, viagem)
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTexto(passageiro.nome)

        // A outra sessão decide primeiro: aceita (204). Uma segunda decisão já dá 409.
        Viagens.decidir(condutor, pedido, "aceitar")
        val conflito = Participacoes.tentarDecidir(condutor, pedido, "rejeitar")
        assertEquals(409, conflito.codigo)

        // No ecrã, ainda com o pedido pendente: rejeitar dá o conflito e as listas são relidas.
        compose.tocar("Rejeitar")
        compose.tocar("Confirmar")
        compose.esperarTexto(erroDe(conflito))
        compose.esperarTexto("Não há pedidos por decidir.")
        compose.esperarTextoQueContem(passageiro.nome)

        val pedidos = Participacoes.pedidosDe(passageiro)
        assertEquals(1, pedidos.length())
        assertEquals("Aceite", pedidos.getJSONObject(0).getString("estado"))
        assertEquals(1, Participacoes.aceites(condutor, viagem.id).length())
        assertEquals(viagem.lugares - 1, Participacoes.lugares(condutor, viagem.id))
    }

    /** Número de pontos da rota guardada da viagem, lida pela API com a sessão de `conta`. */
    private fun pontosDaRota(conta: Conta, viagem: ViagemDeTeste): Int =
        Viagens.rota(conta, viagem.id).getJSONArray("pontosOrdenados").length()

    /** As três linhas da simulação como a app as escreve, a partir da resposta da API. */
    private fun linhasDaSimulacao(s: JSONObject) = listOf(
        textoDaSimulacao(
            "Original",
            s.getDouble("distanciaOriginalKm"),
            s.getInt("duracaoOriginalMinutos")
        ),
        textoDaSimulacao(
            "Simulada",
            s.getDouble("distanciaSimuladaKm"),
            s.getInt("duracaoSimuladaMinutos")
        ),
        textoDaSimulacao(
            "Desvio",
            s.getDouble("desvioDistanciaKm"),
            s.getInt("desvioDuracaoMinutos")
        )
    )
}
