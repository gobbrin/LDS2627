package pt.ipca.g15.campuscarpool.sistema

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mensagens, avisos e notificações feitos e lidos pela API real do anfitrião (especificação
 * mobile §4, AUX-13: «semear notificações, mensagens e avisos»), para preparar os testes de F005
 * e F006 e para os oráculos do lado da API.
 */
object Comunicacao {
    /** Envia uma mensagem 1 para 1 de `de` para `para` (`POST /mensagens`); devolve a criada. */
    fun enviarMensagem(de: Conta, para: Conta, texto: String): JSONObject {
        val corpo = JSONObject().put("destinatarioId", para.id).put("conteudo", texto)
        return JSONObject(AnfitriaoDeTeste.pedirApi("POST", "/mensagens", 201, corpo, de.token))
    }

    /** Mensagens recentes da conversa de `conta` com `outroId`, da mais antiga à mais recente. */
    fun conversa(conta: Conta, outroId: String): JSONArray = JSONArray(
        AnfitriaoDeTeste.pedirApi("GET", "/mensagens/conversa/$outroId", 200, token = conta.token)
    )

    /** Conteúdos das mensagens de uma conversa, pela ordem da API. */
    fun conteudos(mensagens: JSONArray): List<String> =
        List(mensagens.length()) { mensagens.getJSONObject(it).getString("conteudo") }

    /** O condutor publica um aviso na viagem (`POST /viagens/{id}/avisos`). */
    fun publicarAviso(condutor: Conta, viagemId: String, texto: String) {
        val corpo = JSONObject().put("conteudo", texto)
        AnfitriaoDeTeste.pedirApi("POST", "/viagens/$viagemId/avisos", 201, corpo, condutor.token)
    }

    /** Avisos da viagem lidos por `conta`, sem exigir sucesso (403 a quem não pode). */
    fun avisos(conta: Conta, viagemId: String): RespostaHttp = AnfitriaoDeTeste.pedir(
        "GET",
        AnfitriaoDeTeste.api + "viagens/$viagemId/avisos",
        token = conta.token
    )

    /** Página 1 das notificações de `conta` (até 50), da mais recente para a mais antiga. */
    fun notificacoes(conta: Conta): JSONArray = JSONObject(
        AnfitriaoDeTeste.pedirApi(
            "GET",
            "/notificacoes?pagina=1&tamanhoPagina=50",
            200,
            token = conta.token
        )
    ).getJSONArray("itens")

    /** As notificações de `conta` com este título (por exemplo «Pedido aceite»). */
    fun notificacoesComTitulo(conta: Conta, titulo: String): List<JSONObject> {
        val todas = notificacoes(conta)
        return List(todas.length()) { todas.getJSONObject(it) }.filter {
            it.getString("titulo") == titulo
        }
    }

    /** Verdadeiro se a notificação já foi lida (`lidaEm` preenchido). */
    fun lida(notificacao: JSONObject): Boolean = !notificacao.isNull("lidaEm")

    /** Marca uma notificação de `conta` como lida pela API (`PUT /notificacoes/{id}/ler`). */
    fun marcarLida(conta: Conta, notificacaoId: String) {
        AnfitriaoDeTeste.pedirApi(
            "PUT",
            "/notificacoes/$notificacaoId/ler",
            204,
            token = conta.token
        )
    }

    /**
     * O condutor muda a partida da viagem e mantém os lugares (`PUT /viagens/{id}`); os
     * passageiros aceites recebem a notificação «Alteração da viagem».
     */
    fun alterarPartida(condutor: Conta, viagem: ViagemDeTeste, partida: Instant) {
        val corpo = JSONObject().put("partidaEm", partida.toString()).put("lugares", viagem.lugares)
        AnfitriaoDeTeste.pedirApi("PUT", "/viagens/${viagem.id}", 204, corpo, condutor.token)
    }

    /** Conversas de `conta` (`GET /mensagens/conversas`, página 1), a mais recente primeiro. */
    fun conversas(conta: Conta): JSONArray = JSONObject(
        AnfitriaoDeTeste.pedirApi("GET", "/mensagens/conversas", 200, token = conta.token)
    ).getJSONArray("conversas")
}

/**
 * Campo de texto com limite visível (`CampoComLimite`: mensagem e aviso), pelo rótulo. Estes
 * campos não têm `testTag`; o rótulo faz parte do texto do campo.
 */
fun ComposeTestRule.campoComRotulo(rotulo: String): SemanticsNodeInteraction =
    onNode(hasSetTextAction() and hasText(rotulo))

/** Texto escrito no campo com este rótulo. */
fun ComposeTestRule.textoDoCampoComRotulo(rotulo: String): String =
    campoComRotulo(rotulo).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

/**
 * Toca no botão cujo texto contém `parte` (por exemplo, uma conversa da lista, cujo texto é
 * «nome · data» e o início da última mensagem).
 */
fun ComposeTestRule.tocarNoQueContem(parte: String) {
    val botao = onNode(hasText(parte, substring = true) and hasClickAction())
    deslocarAte(botao)
    botao.performClick()
}

/** Verdadeiro se não há nenhuma `WebView` na hierarquia de vistas da atividade (RNF-SEG-12). */
fun <A : ComponentActivity> RegraDaApp<A>.semWebView(): Boolean {
    var encontrou = false
    activityRule.scenario.onActivity { encontrou = temWebView(it.window.decorView) }
    return !encontrou
}

/** Procura uma `WebView` em `vista` e nas vistas dentro dela. */
private fun temWebView(vista: View): Boolean {
    if (vista is WebView) return true
    if (vista !is ViewGroup) return false
    return (0 until vista.childCount).any { temWebView(vista.getChildAt(it)) }
}

/** Escreve `texto` no campo com este rótulo, depois de o apagar. */
fun ComposeTestRule.escreverNoCampo(rotulo: String, texto: String) {
    val campo = campoComRotulo(rotulo)
    deslocarAte(campo)
    campo.performTextClearance()
    if (texto.isNotEmpty()) campo.performTextInput(texto)
}
