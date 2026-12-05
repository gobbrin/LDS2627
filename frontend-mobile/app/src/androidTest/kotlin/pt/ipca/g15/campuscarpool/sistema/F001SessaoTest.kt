package pt.ipca.g15.campuscarpool.sistema

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.data.session.AndroidSessionStore
import pt.ipca.g15.campuscarpool.data.session.SessaoManager

/**
 * Testes de sistema de F001 (sessão) no emulador, contra a API real do anfitrião de teste.
 * Cada teste tem no nome o identificador do cenário da especificação mobile (TSM-xxx).
 */
@RunWith(AndroidJUnit4::class)
class F001SessaoTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    /**
     * TSM-009 — Início de sessão válido e credenciais erradas (RF-F001-10, RF-F001-11).
     * Palavra-passe errada e email inexistente dão «Credenciais inválidas.» (texto da API, 401) sem
     * mostrar a palavra-passe nem abrir sessão; as credenciais certas abrem a área autenticada, e a
     * sessão guardada pela app é da conta certa (oráculo pela API, `GET /autenticacao/me`).
     */
    @Test fun tsm009InicioDeSessaoValidoECredenciaisErradas() {
        val conta = Contas.criarContaConfirmada("CD")
        compose.onNodeWithText("Entrar").performClick()

        // 1. Palavra-passe errada para o email da conta.
        val palavraErrada = Contas.palavraPasseValida()
        submeterEntrada(conta.email, palavraErrada)
        compose.esperarCampoVazio("login-password")
        compose.onNodeWithText("Credenciais inválidas.").assertIsDisplayed()
        assertFalse("A palavra-passe ficou visível.", compose.haTextoQueContem(palavraErrada))
        confirmarSemSessaoNaApp("Abriu sessão com a palavra-passe errada.")

        // 2. Email que não existe, com uma palavra-passe válida.
        submeterEntrada(Contas.emailUnico("NC"), conta.palavraPasse)
        compose.esperarCampoVazio("login-password")
        compose.onNodeWithText("Credenciais inválidas.").assertIsDisplayed()
        assertFalse("A palavra-passe ficou visível.", compose.haTextoQueContem(conta.palavraPasse))
        confirmarSemSessaoNaApp("Abriu sessão com um email inexistente.")

        // 3. Credenciais certas: a área autenticada abre no ecrã inicial com sessão.
        submeterEntrada(conta.email, conta.palavraPasse)
        compose.esperarTexto("Terminar sessão")
        val token = checkNotNull(tokenDaApp()) { "A app não guardou a sessão." }
        assertEquals(conta.id, Contas.idDaSessao(token))

        // Os dados da conta aparecem no perfil, lidos da API com a sessão da app.
        compose.onNodeWithText("Perfil").performClick()
        compose.esperarTexto(conta.nome)
        compose.esperarTexto(conta.email)
    }

    /**
     * TSM-010 — Persistência da sessão e logout (RF-F001-12). A sessão fica guardada cifrada
     * (`AndroidSessionStore`) e resiste à recriação da atividade e a um arranque novo da sessão a
     * partir do armazenamento; terminar sessão apaga-a, a API passa a recusar o token (401) e o
     * Voltar não reabre a zona privada.
     *
     * Desvio: o processo da app não é morto (mataria também o teste); o arranque a frio é
     * simulado com um `SessaoManager` novo sobre o mesmo armazenamento, que é o que a app faz.
     */
    @Test fun tsm010PersistenciaDaSessaoELogout() {
        val conta = Contas.criarContaConfirmada("CD")
        compose.iniciarSessao(conta)
        val token = checkNotNull(tokenDaApp())
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext

        // 1. Guardada no armazenamento cifrado e válida na API.
        val guardada = checkNotNull(AndroidSessionStore(contexto).ler()) { "Sessão não guardada." }
        // Compara sem assertEquals: numa falha, os dois tokens iriam para a saída do teste (I095).
        assertTrue("O token guardado não é o da sessão da app.", token == guardada.accessToken)
        assertEquals(conta.id, Contas.idDaSessao(token))

        // 2. Reinício: a atividade recriada continua na área autenticada, e uma sessão nova
        //    criada a partir do armazenamento (arranque a frio) recupera a mesma conta.
        compose.activityRule.scenario.recreate()
        compose.esperarTexto("Terminar sessão")
        val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val arranque = SessaoManager(AndroidSessionStore(contexto), guardada.backend, ambito)
            assertEquals(conta.id, arranque.estado.value?.utilizadorId)
        } finally {
            ambito.cancel()
        }

        // 3. Terminar sessão: dados locais apagados e token revogado na API.
        compose.tocar("Terminar sessão")
        compose.esperarTexto("Sessão terminada.")
        compose.esperarTexto("Entrar")
        confirmarSemSessaoNaApp()
        assertTrue("A sessão continua guardada.", AndroidSessionStore(contexto).ler() == null)
        val comTokenRevogado = AnfitriaoDeTeste.pedir(
            "GET",
            AnfitriaoDeTeste.api + "autenticacao/me",
            token = token
        )
        assertEquals(401, comTokenRevogado.codigo)

        // 4. Voltar não reabre a zona privada: a app sai (atividade parada ou terminada) ou
        //    fica no ecrã do visitante. A meio da saída a atividade passa por STARTED, já sem a
        //    árvore do Compose: espera-se que saia desse estado intermédio.
        Espresso.pressBackUnconditionally()
        compose.waitUntil(ESPERA_MAXIMA) {
            compose.activityRule.scenario.state != Lifecycle.State.STARTED
        }
        when (val estado = compose.activityRule.scenario.state) {
            Lifecycle.State.RESUMED -> {
                assertFalse(compose.haTexto("Terminar sessão"))
                assertFalse(compose.haTexto("As minhas viagens"))
                compose.esperarTexto("Entrar")
            }
            else -> assertTrue(
                "Estado da atividade depois de Voltar: $estado.",
                estado == Lifecycle.State.CREATED || estado == Lifecycle.State.DESTROYED
            )
        }
        confirmarSemSessaoNaApp()
    }

    /**
     * Preenche o ecrã de entrada (apaga o email anterior) e submete. Não espera pela resposta:
     * numa tentativa falhada, esperar que a app apague a palavra-passe (`esperarCampoVazio`);
     * numa tentativa certa, o ecrã de entrada fecha.
     */
    private fun submeterEntrada(email: String, palavraPasse: String) {
        compose.onNodeWithTag("login-email").performTextClearance()
        compose.onNodeWithTag("login-email").performTextInput(email)
        compose.onNodeWithTag("login-password").performTextInput(palavraPasse)
        compose.onNodeWithTag("login-submit").performClick()
    }
}
