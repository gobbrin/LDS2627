package pt.ipca.g15.campuscarpool.sistema

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import pt.ipca.g15.campuscarpool.MainActivity
import pt.ipca.g15.campuscarpool.ui.comunidade.PUSH_INATIVO
import pt.ipca.g15.campuscarpool.ui.comunidade.SEM_PERMISSAO

/** Pacotes do controlador de permissões do Android: o AOSP e o das imagens com serviços Google. */
private val PACOTES_DO_CONTROLADOR =
    setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")

/** Identificadores do botão «Não permitir»: no primeiro pedido e nos seguintes. */
private val IDS_DE_RECUSA =
    listOf("permission_deny_button", "permission_deny_and_dont_ask_again_button")

/**
 * TSM-054 (em parte), numa execução à parte: a app corre sem a autorização de notificações.
 *
 * Retirar uma autorização com a app aberta termina o processo, e os testes correm no mesmo
 * processo da app. Por isso o `e2e/correr.sh` retira-a antes de arrancar esta classe
 * (`pm revoke`) e passa o argumento `semNotificacoes=true`, para a [PreparacaoDoDispositivo] não
 * a voltar a dar. Na execução principal esta classe fica de fora (`-e notClass`).
 */
@RunWith(AndroidJUnit4::class)
class F006SemPermissaoTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    /** Primeiro prepara o emulador (sem sessão, anfitrião pronto), só depois abre a atividade. */
    @get:Rule val regras: RuleChain = RuleChain.outerRule(PreparacaoDoDispositivo()).around(compose)

    private val instrumentacao get() = InstrumentationRegistry.getInstrumentation()

    /**
     * TSM-054 (em parte) — Permissão de notificações negada (RF-F006-18; RNF-USA-02). Ao entrar a
     * app pede a autorização, que é recusada; a pesquisa e a caixa continuam a funcionar, o ecrã
     * diz que o push está desativado e «Ativar push de pedidos» volta a pedir (a recusa não ficou
     * guardada). A remoção do token no fim da sessão precisa de um token FCM real (desvio).
     */
    @Test fun tsm054PermissaoDeNotificacoesNegada() {
        val condutor = Contas.criarContaConfirmada("CD")
        val viagem = Viagens.criar(condutor)
        val a = Contas.criarContaConfirmada("PA")
        Viagens.passageiroAceite(condutor, a, viagem)

        // 1. Ao entrar, o pedido do Android aparece e é recusado.
        compose.submeterEntrada(a)
        recusarPedidoDoAndroid()
        compose.esperarTexto("Terminar sessão")

        // 2. A pesquisa e a caixa funcionam sem push.
        compose.abrirDetalhePelaPesquisa(viagem)
        compose.abrirSeparador("Notificações")
        compose.esperarTexto("Nova: Pedido aceite")
        compose.esperarTexto(PUSH_INATIVO)

        // 3. «Ativar push de pedidos» volta a pedir; recusado outra vez, a caixa avisa.
        compose.tocar("Ativar push de pedidos")
        recusarPedidoDoAndroid()
        compose.esperarTexto(SEM_PERMISSAO)
        compose.esperarTexto(PUSH_INATIVO)
    }

    /**
     * Espera pelo diálogo de autorização do Android (outra app à frente da nossa) e toca no botão
     * de recusa, como o utilizador que diz «Não permitir» (o botão Voltar só dispensaria o
     * pedido). Na segunda vez, o Android mostra o botão «Não permitir» com outro identificador.
     * Só aceita o pedido que tem o nome da nossa app. Falha se ele não aparecer (a app não pediu a
     * autorização) ou se não fechar depois do toque; no fim, a janela ativa tem de ser a da app.
     */
    private fun recusarPedidoDoAndroid() {
        val automacao = instrumentacao.uiAutomation
        // Sem estas opções, o serviço de acessibilidade dos testes não vê os identificadores nem
        // as janelas que não são a ativa (o diálogo pode não ser a janela ativa).
        automacao.serviceInfo = automacao.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        // Nome da app como o Android o mostra no pedido («Permitir que a Campus Carpool…»).
        val nomeDaApp = instrumentacao.targetContext.applicationInfo
            .loadLabel(instrumentacao.targetContext.packageManager).toString()
        var botao: AccessibilityNodeInfo? = null
        compose.waitUntil(ESPERA_MAXIMA) {
            val janela = janelaDoControlador(automacao)
            // Só um pedido que fala da nossa app (nunca o de outra app) serve.
            val daNossaApp = janela?.findAccessibilityNodeInfosByText(nomeDaApp)?.isNotEmpty()
            botao = if (daNossaApp == true) botaoDeRecusa(janela) else null
            botao != null
        }
        assertTrue("O toque em recusar falhou.", botao!!.performAction(ACTION_CLICK))
        val pacote = instrumentacao.targetContext.packageName
        compose.waitUntil(ESPERA_MAXIMA) {
            janelaDoControlador(automacao) == null &&
                automacao.rootInActiveWindow?.packageName == pacote
        }
    }

    /**
     * Raiz da janela do controlador de permissões do Android, ou null se não estiver no ecrã.
     * Procura em todas as janelas, mas só aceita os dois pacotes do controlador
     * ([PACOTES_DO_CONTROLADOR]); nunca uma janela de outra app.
     */
    private fun janelaDoControlador(automacao: UiAutomation): AccessibilityNodeInfo? {
        for (janela in automacao.windows) {
            val raiz = janela.root ?: continue
            if (raiz.packageName?.toString() in PACOTES_DO_CONTROLADOR) return raiz
        }
        return null
    }

    /**
     * Botão de recusa na janela do controlador (`permission_deny_button`, ou
     * `permission_deny_and_dont_ask_again_button` no segundo pedido), ou null se ainda não
     * estiver lá. Nas imagens com os serviços da Google a janela é da app
     * `com.google.android.permissioncontroller`, mas os identificadores podem ter o prefixo AOSP
     * `com.android.permissioncontroller` (visto no Pixel_9, API 37) ou o do pacote da janela.
     */
    private fun botaoDeRecusa(janela: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val prefixos = listOf("com.android.permissioncontroller", janela.packageName.toString())
        for (prefixo in prefixos.distinct()) {
            for (id in IDS_DE_RECUSA) {
                val encontrados = janela.findAccessibilityNodeInfosByViewId("$prefixo:id/$id")
                if (encontrados.isNotEmpty()) return encontrados.first()
            }
        }
        return null
    }
}
