package pt.ipca.g15.campuscarpool.sistema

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
import pt.ipca.g15.campuscarpool.ui.comunidade.PedidoPassageiroVm
import pt.ipca.g15.campuscarpool.ui.comunidade.textoDaSimulacao

/**
 * Testes de sistema de F004 do lado do passageiro (simular, enviar e cancelar o pedido) no
 * emulador, contra a API real do anfitrião de teste: TSM-033, 034, 035, 038, 067 e 068. O
 * condutor age pela API (outro dispositivo), salvo quando o cenário pede o ecrã dele.
 */
@RunWith(AndroidJUnit4::class)
class F004PedidosTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-033 — Submeter pedido de participação válido (RF-F004-01, 02, 13). O pedido, enviado sem
     * confirmação, fica Pendente e não ocupa lugar; o condutor recebe a notificação e vê o pedido.
     */
    @Test fun tsm033SubmeterPedidoDeParticipacaoValido() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        val recolha = "Maia ${viagem.sufixo}"
        compose.iniciarSessao(passageiro)
        compose.abrirParticipacaoPelaPesquisa(viagem)

        compose.escrever("comunidade-Recolha (opcional)", recolha)
        compose.tocar("Enviar pedido")

        compose.esperarTexto("Já tens um pedido pendente nesta viagem.")
        compose.esperarTexto("O teu pedido nesta viagem está pendente.")
        val pedidos = Participacoes.pedidosDe(passageiro)
        assertEquals(1, pedidos.length())
        assertEquals("Pendente", pedidos.getJSONObject(0).getString("estado"))
        assertEquals(recolha, pedidos.getJSONObject(0).getString("pontoRecolha"))
        assertEquals(viagem.lugares, Participacoes.lugares(condutor, viagem.id))
        assertEquals(
            1,
            Comunicacao.notificacoesComTitulo(condutor, "Pedido recebido").count {
                it.optString("viagemId") == viagem.id
            }
        )

        // O condutor vê o pedido na gestão da viagem.
        compose.trocarDeConta(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTexto(passageiro.nome)
        compose.esperarTextoQueContem(recolha)
    }

    /**
     * TSM-034 — Impedir pedido duplicado e viagem inválida (RF-F004-05, 06, 13, 18, 20, 21).
     * Pontos vazios, iguais aos da viagem ou com mais de 200 caracteres são recusados com a causa;
     * com um pedido pendente não há segundo formulário (a API recusa o duplicado); numa viagem
     * sem lugares, que já partiu ou que não está ativa, lê-se o motivo em vez do formulário.
     */
    @Test fun tsm034ImpedirPedidoDuplicadoEViagemInvalida() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        compose.iniciarSessao(passageiro)
        compose.abrirParticipacaoPelaPesquisa(viagem)

        // 1. Pontos inválidos: vazios (o ecrã avisa), igual ao destino da viagem e longo (a API).
        compose.tocar("Enviar pedido")
        compose.esperarTexto(PedidoPassageiroVm.SEM_PONTOS)
        for (recolha in listOf(viagem.destino, "R".repeat(201))) {
            val recusa = Participacoes.tentarPedir(passageiro, viagem.id, recolha, null)
            assertTrue("Pedido inválido deu ${recusa.codigo}.", recusa.codigo in 400..499)
            compose.escrever("comunidade-Recolha (opcional)", recolha)
            compose.tocar("Enviar pedido")
            compose.esperarTexto(erroDe(recusa))
        }
        assertEquals(0, Participacoes.pedidosDe(passageiro).length())

        // 2. Pedido válido; depois, nem formulário nem segundo pedido (a API recusa com 409).
        compose.escrever("comunidade-Recolha (opcional)", "Maia ${viagem.sufixo}")
        compose.tocar("Enviar pedido")
        compose.esperarTexto("Já tens um pedido pendente nesta viagem.")
        assertFalse(compose.haTexto("Enviar pedido"))
        val duplicado = Participacoes.tentarPedir(passageiro, viagem.id, "Trofa", null)
        assertEquals(409, duplicado.codigo)
        assertEquals(1, Participacoes.pedidosDe(passageiro).length())
        assertEquals(viagem.lugares, Participacoes.lugares(condutor, viagem.id))

        // 3. Viagens sem elegibilidade, vistas por quem já lá teve um pedido (rejeitado).
        val cheia = viagemComPedidoRejeitado(condutor, passageiro, lugares = 1)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PB"), cheia)
        val partida = viagemComPedidoRejeitado(condutor, passageiro)
        AnfitriaoDeTeste.recuarPartida(partida.id)
        val inativa = viagemComPedidoRejeitado(condutor, passageiro)
        Viagens.indisponibilizar(condutor, inativa)
        val motivos = mapOf(
            cheia to "Esta viagem não tem lugares disponíveis.",
            partida to "Esta viagem já não aceita pedidos (já partiu).",
            inativa to "Esta viagem já não aceita pedidos (não está ativa)."
        )
        for ((v, motivo) in motivos) {
            abrirParticipacaoPelosMeusPedidos(v)
            compose.esperarTexto(motivo)
            assertFalse(compose.haTexto("Enviar pedido"))
            assertFalse(compose.haTexto("Ver o impacto do meu pedido"))
        }
    }

    /**
     * TSM-035 — Condutor não pede lugar na própria viagem (RF-F004-05). No detalhe da própria
     * viagem não há formulário do pedido (só a gestão dos pedidos); a API recusa o pedido.
     */
    @Test fun tsm035CondutorNaoPedeLugarNaPropriaViagem() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        compose.iniciarSessao(condutor)

        compose.abrirGestaoDePedidos(viagem)

        assertFalse(compose.haTexto("Enviar pedido"))
        assertFalse(compose.haTexto("Ver o impacto do meu pedido"))
        assertFalse(compose.haTexto("Contactar condutor"))
        assertTrue(compose.haTexto("Não há pedidos por decidir."))
        val recusa = Participacoes.tentarPedir(condutor, viagem.id, "Maia ${viagem.sufixo}", null)
        assertTrue("O pedido do condutor deu ${recusa.codigo}.", recusa.codigo in 400..499)
        assertEquals(0, Participacoes.pendentes(condutor, viagem.id).length())
        assertEquals(0, Participacoes.pedidosDe(condutor).length())
    }

    /**
     * TSM-038 — Passageiro cancela pedido pendente ou aceite (RF-F004-15, 16, 17). Cancelar o
     * pendente e o aceite (que liberta o lugar); depois da partida o aceite já não mostra
     * «Cancelar» (a API recusa) e o pendente ainda mostra.
     */
    @Test fun tsm038PassageiroCancelaPedidoPendenteOuAceite() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val comPendente = Viagens.criar(condutor)
        val pendente = Viagens.pedir(passageiro, comPendente)
        val comAceite = Viagens.criar(condutor)
        val aceite = Viagens.passageiroAceite(condutor, passageiro, comAceite)
        compose.iniciarSessao(passageiro)

        // 1. Cancelar o pendente, no detalhe da viagem: o formulário volta.
        cancelarNoDetalhe(comPendente)
        assertEquals("Cancelada", Participacoes.estadoDoPedido(passageiro, pendente))

        // 2. Cancelar o aceite: o lugar volta a estar livre.
        assertEquals(comAceite.lugares - 1, Participacoes.lugares(condutor, comAceite.id))
        cancelarNoDetalhe(comAceite)
        assertEquals("Cancelada", Participacoes.estadoDoPedido(passageiro, aceite))
        assertEquals(comAceite.lugares, Participacoes.lugares(condutor, comAceite.id))

        // 3. Depois da partida: o aceite sem «Cancelar» (a API recusa), o pendente com.
        val partidaAceite = Viagens.criar(condutor)
        val aceiteJaPartiu = Viagens.passageiroAceite(condutor, passageiro, partidaAceite)
        AnfitriaoDeTeste.recuarPartida(partidaAceite.id)
        val partidaPendente = Viagens.criar(condutor)
        Viagens.pedir(passageiro, partidaPendente)
        AnfitriaoDeTeste.recuarPartida(partidaPendente.id)
        compose.abrirSeparador("Participações")
        compose.esperarTextoQueContem(partidaAceite.origem)
        compose.esperarTextoQueContem(partidaPendente.origem)
        // Das quatro viagens, só o pendente da que já partiu ainda se cancela.
        assertEquals(1, compose.contar(hasText("Cancelar") and hasClickAction()))
        val recusa = Participacoes.tentarDecidir(passageiro, aceiteJaPartiu, "cancelar")
        assertEquals(409, recusa.codigo)
        abrirParticipacaoPelosMeusPedidos(partidaAceite)
        compose.esperarTexto("Este pedido aceite já não se pode cancelar: a viagem já partiu.")
        assertFalse(compose.haTexto("Cancelar"))
    }

    /**
     * TSM-067 — Simular o pedido antes de enviar (RF-F004-22, RF-F008-06, 09). Quem ainda não
     * pediu vê as distâncias e durações atuais e resultantes e o mapa com os seus pontos, sem a
     * recolha de outro passageiro, e nada é gravado.
     */
    @Test fun tsm067SimularOPedidoAntesDeEnviar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        val recolhaDoAceite = "Trofa ${viagem.sufixo}"
        val aceite = Contas.criarContaConfirmada("PC")
        Viagens.passageiroAceite(condutor, aceite, viagem, recolhaDoAceite)
        val passageiro = Contas.criarContaConfirmada("PB")
        val recolha = "Maia ${viagem.sufixo}"
        val lugaresAntes = Participacoes.lugares(condutor, viagem.id)
        compose.iniciarSessao(passageiro)
        compose.abrirParticipacaoPelaPesquisa(viagem)
        val marcadoresDoDetalhe = compose.mapaDesenhado().marcadores

        compose.escrever("comunidade-Recolha (opcional)", recolha)
        compose.tocar("Ver o impacto do meu pedido")

        compose.esperarTexto("A simulação não altera a viagem.")
        val simulada = JSONObject(Participacoes.simularPedido(passageiro, viagem.id, recolha).corpo)
        compose.esperarTexto(
            textoDaSimulacao(
                "Original",
                simulada.getDouble("distanciaOriginalKm"),
                simulada.getInt("duracaoOriginalMinutos")
            )
        )
        compose.esperarTexto(
            textoDaSimulacao(
                "Simulada",
                simulada.getDouble("distanciaSimuladaKm"),
                simulada.getInt("duracaoSimuladaMinutos")
            )
        )
        // O mapa da simulação: a origem, a recolha de PB e o destino; nada da recolha de PC.
        val pontosSimulados =
            simulada.getJSONObject("rotaSimulada").getJSONArray("pontosOrdenados")
        assertEquals(3, pontosSimulados.length())
        compose.waitUntil(ESPERA_MAXIMA) {
            compose.mapaNoEcra().marcadores == marcadoresDoDetalhe + 3
        }
        assertFalse(compose.haTextoQueContem(recolhaDoAceite))

        // Sair sem enviar: «Os meus pedidos» vazio; o condutor sem pendentes e os mesmos lugares.
        compose.abrirSeparador("Participações")
        compose.esperarTexto("Os meus pedidos")
        assertFalse(compose.haTexto("Abrir viagem"))
        assertEquals(0, Participacoes.pedidosDe(passageiro).length())
        assertEquals(0, Participacoes.pendentes(condutor, viagem.id).length())
        assertEquals(lugaresAntes, Participacoes.lugares(condutor, viagem.id))
    }

    /**
     * TSM-068 — Simulação do pedido recusada (RF-F004-22, 06, 01; RNF-USA-02). Com um pedido
     * pendente não há simulação (a API recusa com 409); numa viagem cheia a ação não é oferecida;
     * com os mapas em falha aparece a mensagem do serviço e os dados ficam; o condutor não a tem.
     */
    @Test fun tsm068SimulacaoDoPedidoRecusada() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PB")
        val recolha = "Maia"

        // Caso 1: com o pedido pendente, sem formulário nem simulação.
        val comPedido = Viagens.criar(condutor)
        Viagens.pedir(passageiro, comPedido)
        val repetido = Participacoes.simularPedido(passageiro, comPedido.id, recolha)
        assertEquals(409, repetido.codigo)
        assertEquals("Já existe um pedido ou participação ativa nesta viagem.", erroDe(repetido))
        compose.iniciarSessao(passageiro)
        compose.abrirParticipacaoPelaPesquisa(comPedido)
        compose.esperarTexto("Já tens um pedido pendente nesta viagem.")
        assertFalse(compose.haTexto("Ver o impacto do meu pedido"))

        // Caso 2: viagem cheia, que a pesquisa não mostra (a ação não é oferecida).
        val cheia = Viagens.criar(condutor, lugares = 1)
        Viagens.passageiroAceite(condutor, Contas.criarContaConfirmada("PA"), cheia)
        assertTrue(Participacoes.simularPedido(passageiro, cheia.id, recolha).codigo in 400..499)
        compose.pesquisar(cheia.origem)
        compose.esperarTexto("0 viagens encontradas")

        // Caso 3: mapas em falha só para PB: a mensagem do serviço e a recolha mantida.
        val livre = Viagens.criar(condutor)
        compose.abrirParticipacaoPelaPesquisa(livre)
        AnfitriaoDeTeste.falharMapas(passageiro.id, true)
        try {
            val ponto = "$recolha ${livre.sufixo}"
            val falha = Participacoes.simularPedido(passageiro, livre.id, ponto)
            compose.escrever("comunidade-Recolha (opcional)", "$recolha ${livre.sufixo}")
            compose.tocar("Ver o impacto do meu pedido")
            compose.esperarTexto(erroDe(falha))
        } finally {
            AnfitriaoDeTeste.falharMapas(passageiro.id, false)
        }
        val campo = compose.textoDoCampo("comunidade-Recolha (opcional)")
        assertEquals("$recolha ${livre.sufixo}", campo)
        assertFalse(compose.haTexto("A simulação não altera a viagem."))
        assertEquals(1, Participacoes.pedidosDe(passageiro).length())

        // Caso 4: o condutor, na própria viagem, não tem a ação.
        compose.trocarDeConta(condutor)
        compose.abrirGestaoDePedidos(livre)
        assertFalse(compose.haTexto("Ver o impacto do meu pedido"))
        assertEquals(0, Participacoes.pendentes(condutor, livre.id).length())
    }

    /**
     * Viagem nova de `condutor` em que `passageiro` pediu e foi rejeitado: continua a poder abri-la
     * («Os meus pedidos»), mas sem pedido ativo (`minhaParticipacao` a null).
     */
    private fun viagemComPedidoRejeitado(
        condutor: Conta,
        passageiro: Conta,
        lugares: Int = 3
    ): ViagemDeTeste {
        val viagem = Viagens.criar(condutor, lugares = lugares)
        Viagens.decidir(condutor, Viagens.pedir(passageiro, viagem), "rejeitar")
        return viagem
    }

    /**
     * Abre as participações de uma viagem a partir de «Os meus pedidos» («Abrir viagem» do pedido
     * com esta origem), para as viagens que a pesquisa já não mostra.
     */
    private fun abrirParticipacaoPelosMeusPedidos(viagem: ViagemDeTeste) {
        compose.abrirSeparador("Participações")
        compose.esperarTextoQueContem(viagem.origem)
        val posicao = posicaoNosMeusPedidos(viagem)
        compose.tocarNoEnesimo("Abrir viagem", posicao)
        compose.esperarTexto("Detalhe da viagem")
        compose.esperarTextoQueContem(viagem.origem)
        compose.tocar("Pedir ou gerir participação")
        compose.esperarTexto("Participações")
    }

    /** Posição (a contar de 0) do pedido desta viagem em «Os meus pedidos», pela ordem da API. */
    private fun posicaoNosMeusPedidos(viagem: ViagemDeTeste): Int {
        // A mesma leitura que a app faz, com a sessão que a app tem.
        val pedidos = JSONObject(
            AnfitriaoDeTeste.pedirApi(
                "GET",
                "/historico?pagina=1&tamanho=50",
                200,
                token = tokenDaApp()
            )
        ).getJSONArray("pedidosEfetuados")
        val ids = List(pedidos.length()) { pedidos.getJSONObject(it).getString("viagemId") }
        check(viagem.id in ids) { "A viagem ${viagem.id} não está em «Os meus pedidos»." }
        return ids.indexOf(viagem.id)
    }

    /** Abre a viagem pela pesquisa, cancela o pedido com confirmação e espera o formulário. */
    private fun cancelarNoDetalhe(viagem: ViagemDeTeste) {
        compose.abrirParticipacaoPelaPesquisa(viagem)
        compose.tocar("Cancelar")
        compose.esperarTexto("Confirmas que pretendes cancelar esta participação?")
        compose.tocar("Confirmar")
        compose.esperarTexto("Enviar pedido")
    }
}
