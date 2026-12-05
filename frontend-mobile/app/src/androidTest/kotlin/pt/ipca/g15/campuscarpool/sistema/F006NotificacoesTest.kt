package pt.ipca.g15.campuscarpool.sistema

import android.app.NotificationManager
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService

/**
 * Testes de sistema de F006 (notificações, tempo real e toque no push) no emulador, contra a API
 * real do anfitrião de teste: TSM-048 a 051, 053 (em parte), 071, 072, 074 e 077 (o TSM-054 está
 * em [F006SemPermissaoTest]). O tempo real usa o hub real do anfitrião, com bilhete; o push real
 * (FCM) fica de fora.
 */
@RunWith(AndroidJUnit4::class)
class F006NotificacoesTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-048 — Listagem de notificações e estado de leitura (RF-F006-07). Só as notificações de
     * A, a mais recente primeiro; a por ler começa por «Nova:»; abrir a viagem e voltar; sem
     * notificações, «Não existem notificações.».
     */
    @Test fun tsm048ListagemDeNotificacoesEEstadoDeLeitura() {
        val condutor = Contas.criarContaConfirmada("CD")
        val a = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, viagem)
        Comunicacao.alterarPartida(condutor, viagem, Viagens.daquiADias(3))
        val aceite = Comunicacao.notificacoesComTitulo(a, "Pedido aceite").single()
        Comunicacao.marcarLida(a, aceite.getString("id"))
        compose.iniciarSessao(a)

        compose.abrirSeparador("Notificações")

        compose.esperarTexto("1 por ler")
        compose.esperarTexto("Nova: Alteração da viagem")
        compose.esperarTexto("Pedido aceite")
        assertFalse(compose.haTexto("Nova: Pedido aceite"))
        // Só as de A (o «Pedido recebido» é do condutor); a mais recente primeiro.
        assertFalse(compose.haTextoQueContem("Pedido recebido"))
        assertEquals(Comunicacao.notificacoes(a).length(), compose.contar(abrirViagem()))
        assertTrue(posicao("Nova: Alteração da viagem") < posicao("Pedido aceite"))

        // Abrir o detalhe e voltar: a notificação aberta fica lida.
        compose.tocarPelaDescricao("Abrir viagem: Alteração da viagem")
        compose.esperarTexto("Detalhe da viagem")
        compose.esperarTextoQueContem(viagem.origem)
        compose.tocar("Voltar")
        compose.esperarTexto("0 por ler")
        assertTrue(todasLidas(a))

        // Uma conta sem notificações.
        compose.trocarDeConta(Contas.criarContaConfirmada("T3"))
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("Não existem notificações.")
    }

    /**
     * TSM-049 — Marcar notificação como lida (RF-F006-19, 07). O botão diz a que notificação se
     * refere; a leitura fica gravada e a outra notificação continua por ler; outro utilizador não
     * marca esta notificação.
     */
    @Test fun tsm049MarcarNotificacaoComoLida() {
        val condutor = Contas.criarContaConfirmada("CD")
        val a = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, viagem)
        Comunicacao.alterarPartida(condutor, viagem, Viagens.daquiADias(3))
        val aceite = Comunicacao.notificacoesComTitulo(a, "Pedido aceite").single()
        compose.iniciarSessao(a)
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("2 por ler")

        compose.tocarPelaDescricao("Marcar como lida: Pedido aceite")

        compose.esperarTexto("1 por ler")
        compose.tocar("Atualizar")
        compose.esperarTexto("Pedido aceite")
        compose.esperarTexto("Nova: Alteração da viagem")
        assertFalse(compose.haTexto("Nova: Pedido aceite"))
        assertTrue(Comunicacao.lida(Comunicacao.notificacoesComTitulo(a, "Pedido aceite").single()))
        assertFalse(
            Comunicacao.lida(Comunicacao.notificacoesComTitulo(a, "Alteração da viagem").single())
        )
        // Outro utilizador não marca a notificação de A.
        val alheia = AnfitriaoDeTeste.pedir(
            "PUT",
            AnfitriaoDeTeste.api + "notificacoes/${aceite.getString("id")}/ler",
            token = condutor.token
        )
        assertEquals(404, alheia.codigo)
    }

    /**
     * TSM-050 — Marcar todas como lidas (RF-F006-19, 07). As três notificações de A ficam lidas; a
     * de B (o condutor) continua por ler.
     */
    @Test fun tsm050MarcarTodasComoLidas() {
        val condutor = Contas.criarContaConfirmada("CD")
        val a = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, viagem)
        Comunicacao.alterarPartida(condutor, viagem, Viagens.daquiADias(3))
        Comunicacao.publicarAviso(condutor, viagem.id, "Aviso ${viagem.sufixo}")
        assertEquals(3, Comunicacao.notificacoes(a).length())
        val doCondutor = Comunicacao.notificacoes(condutor)
        assertTrue(doCondutor.length() > 0)
        compose.iniciarSessao(a)
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("3 por ler")

        compose.tocar("Marcar todas como lidas")

        compose.esperarTexto("0 por ler")
        compose.tocar("Atualizar")
        compose.esperarTexto("0 por ler")
        assertFalse(compose.haTextoQueContem("Nova: "))
        assertTrue(todasLidas(a))
        val doCondutorDepois = Comunicacao.notificacoes(condutor)
        assertEquals(doCondutor.length(), doCondutorDepois.length())
        for (i in 0 until doCondutorDepois.length()) {
            assertFalse(Comunicacao.lida(doCondutorDepois.getJSONObject(i)))
        }
    }

    /**
     * TSM-051 — Atualização em tempo real do pedido de participação (RF-F006-13, 15). Com a gestão
     * dos pedidos e depois as notificações abertas, um pedido novo, feito noutro cliente, aparece
     * sem tocar em «Atualizar», uma só vez.
     */
    @Test fun tsm051AtualizacaoEmTempoRealDoPedido() {
        val condutor = Contas.criarContaConfirmada("CD")
        val pa = Contas.criarContaConfirmada("PA")
        val pb = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        AnfitriaoDeTeste.limparRegistoDoHub()
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.esperarTexto("Não há pedidos por decidir.")
        esperarLigacaoAoHub(condutor)

        Viagens.pedir(pa, viagem)

        compose.esperarTexto(pa.nome)
        assertEquals(1, compose.contar(hasText(pa.nome)))
        assertFalse(compose.haTexto("Não há pedidos por decidir."))

        // O mesmo nas notificações: o «Pedido recebido» de PB aparece sem atualizar.
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("1 por ler")
        Viagens.pedir(pb, viagem, recolha = "Trofa ${viagem.sufixo}")
        compose.esperarTexto("2 por ler")
        assertEquals(2, compose.contar(hasText("Nova: Pedido recebido")))
    }

    /**
     * TSM-053 (em parte) — Abertura do ecrã correto ao tocar no push (RF-F006-11, 13, 16). O toque
     * simula-se com o `Intent` que a notificação abriria: abre o detalhe da viagem e marca a
     * notificação como lida. O canal «Pedidos de participação» existe desde o arranque. A receção
     * real pelo FCM fica de fora (desvio).
     */
    @Test fun tsm053AberturaDoEcraCorretoAoTocarNoPush() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        Viagens.pedir(Contas.criarContaConfirmada("PA"), viagem)
        val notificacao = Comunicacao.notificacoesComTitulo(condutor, "Pedido recebido").single()
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val canal = contexto.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(PedidosFirebaseService.CANAL)
        assertEquals("Pedidos de participação", canal?.name?.toString())
        compose.iniciarSessao(condutor)

        Ligacoes.toqueNoPush(viagem.id, notificacao.getString("id"))

        compose.esperarTexto("Detalhe da viagem")
        compose.esperarTextoQueContem(viagem.origem)
        compose.waitUntil(ESPERA_MAXIMA) {
            val recebido = Comunicacao.notificacoesComTitulo(condutor, "Pedido recebido")
            Comunicacao.lida(recebido.single())
        }
    }

    /**
     * TSM-071 — Abrir a conversa a partir da notificação de nova mensagem (RF-F006-06, 07, 19). B
     * e D enviam, por esta ordem, uma mensagem a C; a notificação de B abre a conversa com B (pelo
     * `remetenteId`) e fica lida.
     */
    @Test fun tsm071AbrirConversaAPartirDaNotificacao() {
        val b = Contas.criarContaConfirmada("PB")
        val c = Contas.criarContaConfirmada("PC")
        val d = Contas.criarContaConfirmada("T3")
        val s = Viagens.sufixoUnico()
        Comunicacao.enviarMensagem(b, c, "Mensagem de B $s")
        Comunicacao.enviarMensagem(d, c, "Mensagem de D $s")
        val deB = Comunicacao.notificacoesComTitulo(c, "Nova mensagem")
            .single { it.getString("remetenteId") == b.id }
        compose.iniciarSessao(c)
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("2 por ler")

        // A mais recente (a de D) vem primeiro; a de B é a segunda.
        val botoes = compose.onAllNodes(
            hasContentDescription("Abrir conversa: Nova mensagem") and hasClickAction()
        )
        botoes[1].performScrollTo()
        botoes[1].performClick()

        compose.esperarTexto("Conversa com ${b.nome}")
        compose.esperarTexto("Mensagem de B $s")
        assertFalse(compose.haTexto("Mensagem de D $s"))
        compose.waitUntil(ESPERA_MAXIMA) {
            Comunicacao.lida(
                Comunicacao.notificacoesComTitulo(c, "Nova mensagem")
                    .single { it.getString("id") == deB.getString("id") }
            )
        }
    }

    /**
     * TSM-072 — Aviso fica nas notificações e no histórico depois de cancelar (RF-F009-05,
     * RF-F006-05, 07). Antes e depois de B cancelar a participação, a notificação do aviso está na
     * caixa e o aviso no histórico; os avisos da viagem deixam de lhe ser mostrados.
     */
    @Test fun tsm072AvisoFicaDepoisDeCancelar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, b, viagem)
        val aviso = "Encontro no bar ${viagem.sufixo}"
        Comunicacao.publicarAviso(condutor, viagem.id, aviso)
        compose.iniciarSessao(b)

        compose.abrirSeparador("Notificações")
        compose.esperarTexto("Nova: Aviso do condutor")
        compose.esperarTexto(aviso)

        // Cancelar a participação aceite, no detalhe.
        compose.abrirParticipacaoPelaPesquisa(viagem)
        compose.tocar("Cancelar")
        compose.tocar("Confirmar")
        compose.esperarTexto("Enviar pedido")

        compose.abrirSeparador("Notificações")
        compose.esperarTexto(aviso)
        compose.abrirSeparador("Histórico")
        compose.esperarTexto(aviso)
        val avisos = Viagens.historico(b).getJSONArray("avisos")
        assertEquals(aviso, avisos.getJSONObject(0).getString("conteudo"))

        compose.abrirDetalhePelaPesquisa(viagem)
        assertFalse(compose.haTexto("Avisos da viagem"))
        assertEquals(403, Comunicacao.avisos(b, viagem.id).codigo)
    }

    /**
     * TSM-074 — Tempo real com bilhete de uso único (RNF-MAN-05, RF-F006-15). O pedido de PB
     * aparece sem atualizar; antes de cada ligação ao hub a app pediu um bilhete com a sua sessão;
     * o endereço da ligação tem `bilhete=` e não tem `access_token=` nem o token de sessão.
     */
    @Test fun tsm074TempoRealComBilheteDeUsoUnico() {
        val condutor = Contas.criarContaConfirmada("CD")
        val pb = Contas.criarContaConfirmada("PB")
        val viagem = Viagens.criar(condutor)
        AnfitriaoDeTeste.limparRegistoDoHub()
        compose.iniciarSessao(condutor)
        compose.abrirGestaoDePedidos(viagem)
        esperarLigacaoAoHub(condutor)

        Viagens.pedir(pb, viagem)
        compose.esperarTexto(pb.nome)

        val registo = AnfitriaoDeTeste.registoDoHub()
        val ligacoes = registo.filter { !it.eBilhete }
        assertTrue("Nenhuma ligação ao hub registada.", ligacoes.isNotEmpty())
        for (ligacao in ligacoes) {
            assertTrue("Ligação ao hub sem parâmetro de bilhete.", ligacao.comBilhete)
            assertFalse("O endereço da ligação ao hub contém um token de sessão.", ligacao.comToken)
        }
        // Antes de cada ligação, um bilhete pedido com a sessão do condutor.
        var bilhetes = 0
        for (pedido in registo) {
            if (pedido.eBilhete) {
                assertEquals(condutor.id, pedido.conta)
                bilhetes++
            } else {
                assertTrue("Ligação ao hub sem bilhete antes.", bilhetes > 0)
                bilhetes--
            }
        }
    }

    /**
     * TSM-077 — O passageiro vê o pedido aceite sem atualizar (RF-F006-09). Com o detalhe aberto,
     * o condutor aceita o pedido noutro cliente: em 5 s, sem «Atualizar detalhe», o detalhe diz
     * que está aceite e mostra «Passageiros aceites». Rejeitado outro pedido, o formulário volta.
     */
    @Test fun tsm077PassageiroVePedidoAceiteSemAtualizar() {
        val condutor = Contas.criarContaConfirmada("CD")
        val b = Contas.criarContaConfirmada("PB")
        val aceitar = Viagens.criar(condutor)
        val pedidoAceite = Viagens.pedir(b, aceitar)
        val rejeitar = Viagens.criar(condutor)
        val pedidoRejeitado = Viagens.pedir(b, rejeitar)
        AnfitriaoDeTeste.limparRegistoDoHub()
        compose.iniciarSessao(b)

        // 1. Aceitação.
        compose.abrirDetalhePelaPesquisa(aceitar)
        compose.esperarTexto("O teu pedido nesta viagem está pendente.")
        esperarLigacaoAoHub(b)
        Viagens.decidir(condutor, pedidoAceite, "aceitar")
        compose.waitUntil(CINCO_SEGUNDOS) {
            compose.haTexto("O teu pedido nesta viagem está aceite.") &&
                compose.haTexto("Passageiros aceites")
        }

        // 2. Rejeição, com a secção do pedido aberta: o formulário volta.
        compose.abrirParticipacaoPelaPesquisa(rejeitar)
        compose.esperarTexto("Já tens um pedido pendente nesta viagem.")
        Viagens.decidir(condutor, pedidoRejeitado, "rejeitar")
        compose.waitUntil(CINCO_SEGUNDOS) {
            compose.haTexto("Enviar pedido") &&
                !compose.haTexto("O teu pedido nesta viagem está pendente.")
        }
    }

    /**
     * Espera que o hub termine de inicializar a ligação da conta (AUX-13), antes de provocar o evento.
     */
    private fun esperarLigacaoAoHub(conta: Conta) {
        compose.waitUntil(ESPERA_MAXIMA) {
            AnfitriaoDeTeste.ligouAoHub(conta)
        }
    }

    /** Verdadeiro se todas as notificações de `conta` (página 1) estão lidas na API. */
    private fun todasLidas(conta: Conta): Boolean {
        val notificacoes = Comunicacao.notificacoes(conta)
        return (0 until notificacoes.length()).all {
            Comunicacao.lida(notificacoes.getJSONObject(it))
        }
    }

    /** Botões «Abrir viagem» da caixa de notificações (um por notificação com viagem). */
    private fun abrirViagem() = hasText("Abrir viagem") and hasClickAction()

    /** Posição vertical do primeiro elemento com este texto exato. */
    private fun posicao(texto: String): Float =
        compose.onAllNodes(hasText(texto))[0].fetchSemanticsNode().positionInRoot.y

    private companion object {
        /** Prazo do TSM-077: o ecrã atualiza-se em 5 s ou menos. */
        const val CINCO_SEGUNDOS = 5_000L
    }
}
