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
import pt.ipca.g15.campuscarpool.ui.comunidade.AvisosVm
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_CONVERSAS
import pt.ipca.g15.campuscarpool.ui.comunidade.dataPt
import pt.ipca.g15.campuscarpool.ui.comunidade.resumoDaMensagem

/**
 * Testes de sistema de F005 (mensagens 1 para 1 e avisos do condutor) no emulador, contra a API
 * real do anfitrião de teste: TSM-041 a TSM-047. As mensagens e os avisos dos outros
 * utilizadores são preparados pela API (AUX-13).
 */
@RunWith(AndroidJUnit4::class)
class F005ComunicacaoTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-041 — Enviar mensagem a utilizador confirmado (RF-F005-01). A mensagem enviada pelo
     * perfil de B aparece com o remetente e o conteúdo e fica na API; B vê-a na sua lista. O
     * perfil abre-se também pelo nome de um passageiro aceite (detalhe) e pelo nome num pedido
     * (condutor); o próprio perfil não tem «Enviar mensagem»; o campo tem o contador «n/1000».
     */
    @Test fun tsm041EnviarMensagemAUtilizadorConfirmado() {
        val a = Contas.criarContaConfirmada("PA")
        val b = Contas.criarContaConfirmada("PB")
        val texto = "Olá, ainda tens lugar na quinta-feira? ${Viagens.sufixoUnico()}"
        compose.iniciarSessao(a)

        // 1. Pelo perfil público de B: «Enviar mensagem», escrever, enviar.
        abrirConversaPeloPerfil(b)
        compose.esperarTexto("Ainda não há mensagens. Escreve a primeira.")
        compose.escreverNoCampo("Mensagem", texto)
        compose.esperarTexto("${texto.length}/1000")
        compose.tocar("Enviar")
        compose.esperarTexto(texto)
        assertTrue(compose.haTexto("Tu"))
        compose.esperarTexto("0/1000")
        val naApi = Comunicacao.conversa(b, a.id)
        assertEquals(listOf(texto), Comunicacao.conteudos(naApi))
        assertEquals(a.id, naApi.getJSONObject(0).getString("remetenteId"))

        // 2. B reabre a conversa pela lista e vê a mensagem de A; o próprio perfil sem o botão.
        compose.trocarDeConta(b)
        compose.abrirSeparador("Mensagens")
        compose.tocarNoQueContem(a.nome)
        compose.esperarTexto("Conversa com ${a.nome}")
        compose.esperarTexto(texto)
        assertFalse(compose.haTexto("Tu"))
        Ligacoes.perfil(b.id)
        compose.esperarTexto(b.nome)
        assertFalse(compose.haTexto("Enviar mensagem"))

        // 3. Pelo nome de um passageiro aceite no detalhe, e pelo nome de quem pediu (condutor).
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        val pc = Contas.criarContaConfirmada("PC")
        Viagens.passageiroAceite(condutor, a, viagem)
        Viagens.passageiroAceite(condutor, pc, viagem, recolha = "Trofa ${viagem.sufixo}")
        Viagens.pedir(b, viagem, recolha = "Lousado ${viagem.sufixo}")
        compose.trocarDeConta(a)
        compose.abrirDetalhePelaPesquisa(viagem)
        compose.esperarTexto("Passageiros aceites")
        compose.tocar(pc.nome)
        compose.tocar("Enviar mensagem")
        compose.esperarTexto("Conversa com ${pc.nome}")
        compose.trocarDeConta(condutor)
        compose.abrirGestaoDePedidos(viagem)
        compose.tocar(b.nome)
        compose.tocar("Enviar mensagem")
        compose.esperarTexto("Conversa com ${b.nome}")
    }

    /**
     * TSM-042 — Recusar mensagem inválida ou para si próprio (RF-F005-02). «Enviar» fica inativo
     * com o campo vazio ou só com espaços; um texto maior do que 1000 caracteres fica cortado
     * («1000/1000»); o próprio perfil não tem «Enviar mensagem»; nada inválido é enviado.
     */
    @Test fun tsm042RecusarMensagemInvalidaOuParaSiProprio() {
        val a = Contas.criarContaConfirmada("PA")
        val b = Contas.criarContaConfirmada("PB")
        compose.iniciarSessao(a)
        abrirConversaPeloPerfil(b)
        compose.esperarTexto("Ainda não há mensagens. Escreve a primeira.")
        val enviar = compose.onNode(hasText("Enviar") and hasClickAction())

        enviar.assertIsNotEnabled()
        compose.escreverNoCampo("Mensagem", "     ")
        enviar.assertIsNotEnabled()
        compose.escreverNoCampo("Mensagem", "M".repeat(1001))
        assertEquals(1000, compose.textoDoCampoComRotulo("Mensagem").length)
        compose.esperarTexto("1000/1000")
        enviar.assertIsEnabled()
        compose.escreverNoCampo("Mensagem", "")

        Ligacoes.perfil(a.id)
        compose.esperarTexto(a.nome)
        assertFalse(compose.haTexto("Enviar mensagem"))
        // As recusas que o ecrã não deixa fazer, pela API: para si próprio, vazia, longa.
        for ((destinatario, texto) in listOf(a to "Olá", b to " ", b to "M".repeat(1001))) {
            val corpo = JSONObject().put("destinatarioId", destinatario.id).put("conteudo", texto)
            val resposta = AnfitriaoDeTeste.pedir(
                "POST",
                AnfitriaoDeTeste.api + "mensagens",
                corpo,
                a.token
            )
            assertEquals(400, resposta.codigo)
        }
        assertEquals(0, Comunicacao.conversas(a).length())
    }

    /**
     * TSM-043 — Consultar conversas próprias em ordem cronológica (RF-F005-04, 08, 09). Só as
     * conversas de A, a mais recente primeiro, cada uma com «nome · data» e o texto cortado a 80
     * caracteres; as mensagens da conversa pela ordem em que foram enviadas; D não vê nada de A.
     */
    @Test fun tsm043ConsultarConversasPropriasEmOrdemCronologica() {
        val a = Contas.criarContaConfirmada("PA")
        val b = Contas.criarContaConfirmada("PB")
        val c = Contas.criarContaConfirmada("PC")
        val d = Contas.criarContaConfirmada("T3")
        val s = Viagens.sufixoUnico()
        val primeira = "Primeira de B $s"
        val resposta = "Resposta a B $s"
        val longa = "Mensagem longa de C $s: " + "combinamos à porta da escola. ".repeat(4)
        Comunicacao.enviarMensagem(b, a, primeira)
        Comunicacao.enviarMensagem(a, b, resposta)
        Comunicacao.enviarMensagem(c, a, longa)
        compose.iniciarSessao(a)

        compose.abrirSeparador("Mensagens")

        // A conversa com C (a mais recente) antes da de B; «nome · data» e o texto cortado.
        val conversas = Comunicacao.conversas(a)
        assertEquals(2, conversas.length())
        for (i in 0 until conversas.length()) {
            val conversa = conversas.getJSONObject(i)
            val cabecalho = conversa.getString("outroUtilizadorNome") + " · " +
                dataPt(conversa.getString("ultimaMensagemEm"))
            compose.esperarTextoQueContem(cabecalho)
        }
        compose.esperarTextoQueContem(resumoDaMensagem(longa))
        assertTrue(resumoDaMensagem(longa).endsWith("…"))
        assertFalse(compose.haTextoQueContem(longa))
        assertTrue(
            "A conversa mais recente não vem primeiro.",
            posicaoDoQueContem(c.nome) < posicaoDoQueContem(b.nome)
        )

        // Na conversa com B, as mensagens pela ordem de envio.
        compose.tocarNoQueContem(b.nome)
        compose.esperarTexto("Conversa com ${b.nome}")
        compose.esperarTexto(resposta)
        assertTrue(posicaoDoQueContem(primeira) < posicaoDoQueContem(resposta))

        // D não tem conversas nem recebe o conteúdo de A.
        compose.trocarDeConta(d)
        compose.abrirSeparador("Mensagens")
        compose.esperarTexto(SEM_CONVERSAS)
        assertEquals(0, Comunicacao.conversas(d).length())
        assertEquals(0, Comunicacao.conversa(d, a.id).length())
        assertEquals(0, Comunicacao.conversa(d, b.id).length())
    }

    /**
     * TSM-044 — Criar aviso do condutor para participantes (RF-F005-05, 10). O aviso válido fica
     * na API, chega ao passageiro aceite e mostra «Aviso enviado aos passageiros aceites.»; o
     * campo não aceita mais de 100 caracteres (contador «n/100»).
     */
    @Test fun tsm044CriarAvisoDoCondutorParaParticipantes() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, passageiro, viagem)
        val aviso = "Saída 10 min mais tarde ${viagem.sufixo}"
        compose.iniciarSessao(condutor)
        abrirAvisosComoCondutor(viagem)

        compose.escreverNoCampo("Aviso aos passageiros aceites", aviso)
        compose.esperarTexto("${aviso.length}/100")
        compose.tocar("Publicar")

        compose.esperarTexto(AvisosVm.AVISO_ENVIADO)
        compose.esperarTexto(aviso)
        val naApi = objetosDe(Comunicacao.avisos(condutor, viagem.id).corpo)
        assertEquals(listOf(aviso), naApi.map { it.getString("conteudo") })
        assertEquals(
            1,
            Comunicacao.notificacoesComTitulo(passageiro, "Aviso do condutor").count {
                it.getString("conteudo") == aviso
            }
        )

        // Acima do limite: o texto fica cortado nos 100 caracteres.
        compose.escreverNoCampo("Aviso aos passageiros aceites", "A".repeat(101))
        assertEquals(100, compose.textoDoCampoComRotulo("Aviso aos passageiros aceites").length)
        compose.esperarTexto("100/100")
    }

    /**
     * TSM-045 — Consultar avisos e impedir publicação sem autorização (RF-F005-06, 07). O aceite
     * lê o aviso sem poder publicar; o terceiro não tem os avisos (a API recusa); numa viagem que
     * já não está Ativa o condutor lê-os, sem campo e com «Só se publicam avisos em viagens
     * ativas.».
     */
    @Test fun tsm045ConsultarAvisosEImpedirPublicacaoSemAutorizacao() {
        val condutor = Contas.criarContaConfirmada("CD")
        val passageiro = Contas.criarContaConfirmada("PA")
        val terceiro = Contas.criarContaConfirmada("T3")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, passageiro, viagem)
        val aviso = "Levem guarda-chuva ${viagem.sufixo}"
        Comunicacao.publicarAviso(condutor, viagem.id, aviso)

        // 1. O passageiro aceite lê o aviso; não pode publicar.
        compose.iniciarSessao(passageiro)
        compose.abrirDetalhePelaPesquisa(viagem)
        compose.tocar("Avisos da viagem")
        compose.esperarTexto(aviso)
        assertFalse(compose.haTexto("Publicar"))
        assertFalse(compose.haTexto("Só se publicam avisos em viagens ativas."))
        assertEquals(403, publicar(passageiro, viagem).codigo)

        // 2. O terceiro não tem o botão; a API recusa a leitura e a publicação.
        compose.trocarDeConta(terceiro)
        compose.abrirDetalhePelaPesquisa(viagem)
        assertFalse(compose.haTexto("Avisos da viagem"))
        assertFalse(compose.haTextoQueContem(aviso))
        assertEquals(403, Comunicacao.avisos(terceiro, viagem.id).codigo)
        assertEquals(403, publicar(terceiro, viagem).codigo)

        // 3. O condutor, com a viagem indisponibilizada (aberta pelo histórico).
        Viagens.indisponibilizar(condutor, viagem)
        compose.trocarDeConta(condutor)
        compose.abrirSeparador("Histórico")
        compose.esperarTextoQueContem(viagem.origem)
        // A primeira «Abrir viagem» é a das viagens como condutor (a outra é a do pedido recebido).
        compose.tocarNoEnesimo("Abrir viagem", 0)
        compose.esperarTexto("Detalhe da viagem")
        compose.tocar("Avisos da viagem")
        compose.esperarTexto(aviso)
        compose.esperarTexto("Só se publicam avisos em viagens ativas.")
        assertFalse(compose.haTexto("Publicar"))
        assertEquals(1, objetosDe(Comunicacao.avisos(condutor, viagem.id).corpo).size)
    }

    /**
     * TSM-046 — Estado vazio, carregamento e falha de mensagens (RF-F005-08, 09; RNF-USA-02). A
     * conversa vazia diz «Ainda não há mensagens. Escreve a primeira.», que não é um erro; com a
     * API em falha aparece a mensagem da falha; restaurada, a conversa mostra cada mensagem uma
     * só vez. Os avisos vazios dizem «Ainda não há avisos nesta viagem.».
     */
    @Test fun tsm046EstadoVazioCarregamentoEFalhaDeMensagens() {
        val a = Contas.criarContaConfirmada("PA")
        val b = Contas.criarContaConfirmada("PB")
        val texto = "Primeira mensagem ${Viagens.sufixoUnico()}"
        compose.iniciarSessao(a)

        // 1. Conversa vazia: o estado vazio, sem erro.
        abrirConversaPeloPerfil(b)
        compose.esperarTexto("Ainda não há mensagens. Escreve a primeira.")
        assertFalse(compose.haTextoQueContem("indisponível"))
        compose.escreverNoCampo("Mensagem", texto)
        compose.tocar("Enviar")
        compose.esperarTexto(texto)

        // 2. Com a API em falha, a conversa aberta pela lista mostra a falha, não o estado vazio.
        compose.abrirSeparador("Mensagens")
        compose.esperarTextoQueContem(b.nome)
        AnfitriaoDeTeste.falharApi(a.id, true)
        try {
            compose.tocarNoQueContem(b.nome)
            compose.esperarTexto(
                "Serviço temporariamente indisponível. Tenta novamente dentro de momentos."
            )
            assertFalse(compose.haTexto("Ainda não há mensagens. Escreve a primeira."))
            assertFalse(compose.haTexto(texto))
        } finally {
            AnfitriaoDeTeste.falharApi(a.id, false)
        }

        // 3. Restaurada a API, voltar e abrir de novo: a mensagem uma só vez.
        compose.tocar("Voltar")
        compose.tocarNoQueContem(b.nome)
        compose.esperarTexto(texto)
        assertEquals(1, compose.contar(hasText(texto)))
        assertEquals(1, Comunicacao.conversa(a, b.id).length())

        // 4. Avisos de uma viagem sem avisos.
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        compose.trocarDeConta(condutor)
        abrirAvisosComoCondutor(viagem)
    }

    /**
     * TSM-047 — Texto de mensagens e avisos não interpretado como HTML (RF-F005-01, 05;
     * RNF-SEG-12). Os textos X1 a X4 (I090 §6) aparecem tal e qual, sem `WebView` no ecrã.
     */
    @Test fun tsm047TextoDeMensagensEAvisosNaoInterpretadoComoHtml() {
        val a = Contas.criarContaConfirmada("PA")
        val b = Contas.criarContaConfirmada("PB")
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        Viagens.passageiroAceite(condutor, a, viagem)
        for (texto in TEXTOS_HTML) {
            Comunicacao.enviarMensagem(b, a, texto)
            Comunicacao.publicarAviso(condutor, viagem.id, texto)
        }
        compose.iniciarSessao(a)

        abrirConversaPeloPerfil(b)
        for (texto in TEXTOS_HTML) compose.esperarTexto(texto)
        assertTrue(compose.semWebView())

        compose.abrirDetalhePelaPesquisa(viagem)
        compose.tocar("Avisos da viagem")
        for (texto in TEXTOS_HTML) compose.esperarTexto(texto)
        assertTrue(compose.semWebView())
    }

    /** Abre o perfil público de `outro` pela ligação e toca em «Enviar mensagem». */
    private fun abrirConversaPeloPerfil(outro: Conta) {
        Ligacoes.perfil(outro.id)
        compose.esperarTexto(outro.nome)
        compose.tocar("Enviar mensagem")
        compose.esperarTexto("Conversa com ${outro.nome}")
    }

    /**
     * Abre os avisos de uma viagem ativa do condutor (detalhe pela gestão e «Avisos da viagem») e
     * espera pela lista, vazia nas viagens sem avisos.
     */
    private fun abrirAvisosComoCondutor(viagem: ViagemDeTeste) {
        compose.abrirDetalheComoCondutor(viagem)
        compose.tocar("Avisos da viagem")
        compose.esperarTexto("Ainda não há avisos nesta viagem.")
    }

    /** Posição vertical do primeiro elemento cujo texto contém `parte`. */
    private fun posicaoDoQueContem(parte: String): Float =
        compose.onAllNodes(hasText(parte, substring = true))[0].fetchSemanticsNode()
            .positionInRoot.y

    /** Publica um aviso pela API sem exigir sucesso (para as recusas). */
    private fun publicar(conta: Conta, viagem: ViagemDeTeste) = AnfitriaoDeTeste.pedir(
        "POST",
        AnfitriaoDeTeste.api + "viagens/${viagem.id}/avisos",
        JSONObject().put("conteudo", "Aviso indevido"),
        conta.token
    )
}

/** Os textos X1 a X4 do I090 §6, que têm de aparecer tal e qual (RNF-SEG-12). */
val TEXTOS_HTML = listOf(
    "<script>alert(1)</script>",
    "<img src=x onerror=alert(1)>",
    "\"><svg onload=alert(1)>",
    "<b>negrito</b>"
)

/** Os objetos de uma lista JSON da API (`[ {...}, ... ]`). */
fun objetosDe(corpo: String): List<JSONObject> {
    val lista = org.json.JSONArray(corpo)
    return List(lista.length()) { lista.getJSONObject(it) }
}
