package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import pt.ipca.g15.campuscarpool.CampusCarpoolApplication

/**
 * Espera máxima por uma condição no ecrã, em milissegundos. A API do anfitrião responde em
 * milissegundos; o limite largo só cobre um emulador lento. Nunca se usam esperas fixas.
 */
const val ESPERA_MAXIMA = 15_000L

/** Espera até haver no ecrã pelo menos um elemento com este texto exato. */
fun ComposeTestRule.esperarTexto(texto: String) = esperarElemento(hasText(texto))

/** Espera até haver no ecrã um elemento cujo texto contém `texto`. */
fun ComposeTestRule.esperarTextoQueContem(texto: String) =
    esperarElemento(hasText(texto, substring = true))

/**
 * Espera (até `ESPERA_MAXIMA`) que haja no ecrã um elemento que satisfaça `criterio`. Logo depois
 * de uma ligação externa ou de um toque num push, a app pode ainda não ter ecrã nenhum por um
 * instante: a espera continua (`atLeastOneRootRequired = false`) em vez de falhar à primeira leitura.
 */
private fun ComposeTestRule.esperarElemento(criterio: SemanticsMatcher) {
    waitUntil(ESPERA_MAXIMA) {
        onAllNodes(criterio).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }
}

/** Espera até deixar de haver no ecrã elementos cujo texto contém `texto`. */
fun ComposeTestRule.esperarQueDesapareca(texto: String) {
    waitUntil(ESPERA_MAXIMA) { !haTextoQueContem(texto) }
}

/** Verdadeiro se algum elemento do ecrã contém este texto (também dentro de campos de texto). */
fun ComposeTestRule.haTextoQueContem(texto: String): Boolean =
    onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

/** Verdadeiro se algum elemento do ecrã tem exatamente este texto. */
fun ComposeTestRule.haTexto(texto: String): Boolean =
    onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty()

/**
 * Verdadeiro se algum elemento do ecrã tem esta `testTag`. Serve para saber em que ecrã se está
 * quando o texto se repete (desde o redesign, o início também tem «Criar viagem»).
 */
fun ComposeTestRule.haEtiqueta(tag: String): Boolean =
    onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

/**
 * Espera até o campo com esta `testTag` ficar vazio. No ecrã de entrada, a app apaga a
 * palavra-passe quando chega a resposta da API: é o sinal de que a tentativa terminou, mesmo que
 * a mensagem de erro seja igual à da tentativa anterior.
 */
fun ComposeTestRule.esperarCampoVazio(tag: String) {
    waitUntil(ESPERA_MAXIMA) { textoDoCampo(tag)?.isEmpty() == true }
}

/** Texto escrito no campo com esta `testTag`, ou null se o campo não existir. */
fun ComposeTestRule.textoDoCampo(tag: String): String? {
    val campo = onAllNodesWithTag(tag).fetchSemanticsNodes().singleOrNull()
    return campo?.config?.getOrNull(SemanticsProperties.EditableText)?.text
}

/**
 * Toca no único botão (elemento com ação de clique) com este texto exato. Antes, desloca o ecrã
 * até ele, se estiver numa coluna com deslocamento; os botões fora de colunas deslocáveis (por
 * exemplo «Pesquisar e participar», no topo) recebem o toque sem deslocamento.
 */
fun ComposeTestRule.tocar(texto: String) = tocarQuandoAparecer(hasText(texto) and hasClickAction())

/**
 * Toca no botão cuja descrição para o TalkBack é `descricao` (por exemplo «Gerir viagem de A
 * para B», quando há vários botões «Gerir viagem» no ecrã).
 */
fun ComposeTestRule.tocarPelaDescricao(descricao: String) =
    tocarQuandoAparecer(hasContentDescription(descricao) and hasClickAction())

/** Toca no elemento com esta `testTag`, depois de deslocar o ecrã até ele. */
fun ComposeTestRule.tocarNaEtiqueta(tag: String) = tocarQuandoAparecer(hasTestTag(tag))

/**
 * Espera (até `ESPERA_MAXIMA`) que haja no ecrã um elemento que satisfaça `criterio` e toca nele.
 * Um ecrã pode depender de uma resposta da API ainda a caminho (por exemplo, «Criar viagem» só
 * aparece depois de a lista «As minhas viagens» carregar); a espera do Compose não conta com ela.
 */
private fun ComposeTestRule.tocarQuandoAparecer(criterio: SemanticsMatcher) {
    esperarElemento(criterio)
    tocarEm(onNode(criterio))
}

/**
 * Toca no botão com este texto que está na posição `posicao` (a contar de 0, de cima para baixo),
 * quando há vários iguais, por exemplo um «Simular» por pedido pendente.
 */
fun ComposeTestRule.tocarNoEnesimo(texto: String, posicao: Int) =
    tocarEm(onAllNodes(hasText(texto) and hasClickAction())[posicao])

/** Toca no único botão ativo com este texto, quando os outros iguais estão inativos. */
fun ComposeTestRule.tocarNoAtivo(texto: String) =
    tocarEm(onNode(hasText(texto) and hasClickAction() and isEnabled()))

/** Desloca até ao elemento (se houver deslocamento) e toca nele. */
private fun tocarEm(no: SemanticsNodeInteraction) {
    deslocarAte(no)
    no.performClick()
}

/**
 * Desloca o ecrã até ao elemento, se ele estiver dentro de um contentor com deslocamento (uma
 * coluna ou lista com a ação `ScrollBy`). Os elementos fora desses contentores (por exemplo
 * «Pesquisar e participar», no topo) já estão à vista e ficam como estão. Não esconde erros: um
 * elemento que não existe ou um ecrã que não fica pronto fazem falhar o teste.
 */
fun deslocarAte(no: SemanticsNodeInteraction) {
    var pai = no.fetchSemanticsNode().parent
    while (pai != null) {
        if (SemanticsActions.ScrollBy in pai.config) {
            no.performScrollTo()
            return
        }
        pai = pai.parent
    }
}

/** Apaga o campo com esta `testTag` e escreve `texto` nele (vazio: só apaga). */
fun ComposeTestRule.escrever(tag: String, texto: String) {
    val campo = onNodeWithTag(tag)
    deslocarAte(campo)
    campo.performTextClearance()
    if (texto.isNotEmpty()) campo.performTextInput(texto)
}

/** Número de elementos do ecrã que satisfazem `criterio`. */
fun ComposeTestRule.contar(criterio: SemanticsMatcher): Int =
    onAllNodes(criterio).fetchSemanticsNodes().size

/**
 * Inicia sessão pelo ecrã, como o utilizador: no ecrã inicial do visitante toca em «Entrar»,
 * preenche o email e a palavra-passe e espera pela área autenticada («Terminar sessão»).
 */
fun ComposeTestRule.iniciarSessao(conta: Conta) {
    submeterEntrada(conta)
    esperarTexto("Terminar sessão")
}

/** Envia as credenciais de [conta] pelo ecrã, antes de esperar pela resposta ou pelo Android. */
fun ComposeTestRule.submeterEntrada(conta: Conta) {
    esperarTexto("Entrar")
    tocar("Entrar")
    escrever("login-email", conta.email)
    escrever("login-password", conta.palavraPasse)
    tocarNaEtiqueta("login-submit")
}

/** Token da sessão que a app tem neste momento, ou null sem sessão. */
fun tokenDaApp(): String? {
    val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    val app = contexto.applicationContext as CampusCarpoolApplication
    return app.container.sessao.obterToken()
}

/**
 * Falha com [mensagem] se a app tiver uma sessão. Não usa `assertNull`: numa falha, o JUnit
 * escreveria o token na saída do teste, que a pipeline publica (repositório público; I095).
 */
fun confirmarSemSessaoNaApp(mensagem: String = "A app ficou com uma sessão.") {
    if (tokenDaApp() != null) throw AssertionError(mensagem)
}
