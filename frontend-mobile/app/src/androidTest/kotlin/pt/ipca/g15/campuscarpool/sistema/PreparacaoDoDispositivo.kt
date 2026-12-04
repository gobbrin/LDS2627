package pt.ipca.g15.campuscarpool.sistema

import android.Manifest
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.rules.ExternalResource
import pt.ipca.g15.campuscarpool.CampusCarpoolApplication

/** Fuso do emulador em todos os testes, menos durante o TSM-064 (que o muda e repõe). */
const val FUSO_DE_LISBOA = "Europe/Lisbon"

/** Tempo máximo, em segundos, de um comando da shell do emulador. */
private const val LIMITE_DO_COMANDO_S = 30L

/** Tempo máximo, em milissegundos, para o anfitrião voltar a responder depois de religar a rede. */
private const val ESPERA_PELA_REDE_MS = 30_000L

/** Prazo, em milissegundos, de cada tentativa a `/estado` enquanto a rede volta (ligar e ler). */
private const val LIMITE_DA_TENTATIVA_MS = 3_000L

/** Tempo, em milissegundos, em que o anfitrião tem de responder sempre para a rede contar como estável. */
private const val REDE_ESTAVEL_MS = 5_000L

/** Tempo máximo, em milissegundos, para o Android dar a rede como cortada depois do comando. */
private const val ESPERA_PELO_CORTE_MS = 15_000L

/** Primeira versão do Android (11, API 30) com o comando `cmd connectivity airplane-mode`. */
private const val API_COM_MODO_DE_AVIAO_NA_SHELL = 30

/**
 * Regra que prepara o emulador antes de cada teste de sistema e antes de a atividade abrir
 * (usar por fora da regra do Compose, com `RuleChain.outerRule(...)`):
 * 1. repõe a rede (sem modo de avião) e o fuso de Lisboa, se um teste interrompido os deixou
 *    mudados (TSM-063 e TSM-064); se já estiverem certos, não faz nada;
 * 2. confirma que a app aponta para o anfitrião local e que ele responde;
 * 3. concede a autorização de notificações, porque a app a pede ao iniciar sessão (RC26-D2) e o
 *    diálogo do Android taparia o ecrã do teste (salvo na execução sem notificações, TSM-054);
 *    o push real (FCM) não é usado nestes testes;
 * 4. termina a sessão que um teste anterior tenha deixado (na memória e no armazenamento cifrado),
 *    para cada teste começar sem sessão e não depender da ordem.
 */
class PreparacaoDoDispositivo : ExternalResource() {
    override fun before() {
        reporRedeEFuso()
        AnfitriaoDeTeste.confirmarQueEstaPronto()
        concederNotificacoes()
        terminarSessaoDaApp()
    }

    /** Repõe a rede (sem modo de avião) e o fuso de Lisboa, só se estiverem mudados. */
    private fun reporRedeEFuso() {
        if (correrComandoDaShell("getprop persist.sys.timezone").trim() != FUSO_DE_LISBOA) {
            correrComandoDaShell("cmd alarm set-timezone $FUSO_DE_LISBOA")
        }
        if (redeCortada()) {
            mudarModoDeAviao(ligado = false)
            esperarPeloAnfitriao()
        }
    }

    /**
     * No Android 13 ou mais recente, concede `POST_NOTIFICATIONS` à app sem mostrar o diálogo.
     * Não a concede na execução sem notificações (argumento `semNotificacoes=true` do
     * `am instrument`, TSM-054), em que o `correr.sh` a retirou antes de arrancar.
     */
    private fun concederNotificacoes() {
        if (Build.VERSION.SDK_INT < 33) return
        val argumentos = InstrumentationRegistry.getArguments()
        if (argumentos.getString("semNotificacoes") == "true") return
        val instrumentacao = InstrumentationRegistry.getInstrumentation()
        instrumentacao.uiAutomation.grantRuntimePermission(
            instrumentacao.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
    }

    /** Termina a sessão local da app (não revoga no servidor: a conta é descartável). */
    private fun terminarSessaoDaApp() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val app = contexto.applicationContext as CampusCarpoolApplication
        app.container.sessao.terminar()
    }
}

/**
 * Corre um comando da shell do emulador (com as permissões da shell) e devolve a saída. A saída
 * lê-se com limite de tempo: se o comando não acabar em `LIMITE_DO_COMANDO_S` segundos, fecha-se
 * e o teste falha, em vez de ficar preso.
 */
fun correrComandoDaShell(comando: String): String {
    val automacao = InstrumentationRegistry.getInstrumentation().uiAutomation
    val saida = automacao.executeShellCommand(comando)
    val leitor = Executors.newSingleThreadExecutor()
    try {
        val leitura = leitor.submit<String> {
            ParcelFileDescriptor.AutoCloseInputStream(saida).use { String(it.readBytes()) }
        }
        try {
            return leitura.get(LIMITE_DO_COMANDO_S, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            saida.close()
            throw AssertionError("«$comando» não terminou em $LIMITE_DO_COMANDO_S s.", e)
        }
    } finally {
        leitor.shutdownNow()
    }
}

/**
 * Liga ou desliga o modo de avião do emulador, para cortar ou repor a rede. Sem rede, nem a app
 * nem os próprios testes chegam ao anfitrião.
 * - Android 11 (API 30) ou mais recente: `cmd connectivity airplane-mode` (um só comando corta o
 *   Wi-Fi e os dados móveis).
 * - Android 10 (API 29): esse comando não existe, e a shell não pode avisar o sistema de uma
 *   mudança do modo de avião; liga-se ou desliga-se só os dados móveis (`svc data`), a única rede
 *   ligada, porque o `correr.sh` desliga o Wi-Fi no arranque.
 * Ao cortar, espera até o Android dar a rede como cortada: se o comando não tiver efeito, o teste
 * falha aqui, com o motivo, e não à espera do aviso «Sem ligação» no ecrã.
 */
fun mudarModoDeAviao(ligado: Boolean) {
    if (Build.VERSION.SDK_INT >= API_COM_MODO_DE_AVIAO_NA_SHELL) {
        val modoDeAviao = if (ligado) "enable" else "disable"
        correrComandoDaShell("cmd connectivity airplane-mode $modoDeAviao")
    } else {
        val dadosMoveis = if (ligado) "disable" else "enable"
        correrComandoDaShell("svc data $dadosMoveis")
    }
    if (ligado) esperarPeloCorteDaRede()
}

/**
 * Diz se a rede ficou cortada pelo [mudarModoDeAviao] (por um teste interrompido, por exemplo):
 * no Android 11 ou mais recente, pelo modo de avião; no Android 10, por não haver rede ativa.
 */
private fun redeCortada(): Boolean = if (Build.VERSION.SDK_INT >= API_COM_MODO_DE_AVIAO_NA_SHELL) {
    correrComandoDaShell("settings get global airplane_mode_on").trim() == "1"
} else {
    !temRedeAtiva()
}

/** Diz se o Android tem uma rede ativa (Wi-Fi ou dados móveis), pelo `ConnectivityManager`. */
private fun temRedeAtiva(): Boolean {
    val contexto = InstrumentationRegistry.getInstrumentation().targetContext
    return contexto.getSystemService(ConnectivityManager::class.java).activeNetwork != null
}

/**
 * Espera, no máximo `ESPERA_PELO_CORTE_MS`, até o Android deixar de ter uma rede ativa; senão
 * falha, a dizer que o comando não cortou a rede nesta versão do Android.
 */
private fun esperarPeloCorteDaRede() {
    val limite = SystemClock.uptimeMillis() + ESPERA_PELO_CORTE_MS
    while (temRedeAtiva()) {
        if (SystemClock.uptimeMillis() > limite) {
            throw AssertionError(
                "A rede não ficou cortada em ${ESPERA_PELO_CORTE_MS / 1000} s " +
                    "(Android API ${Build.VERSION.SDK_INT})."
            )
        }
        Thread.sleep(250)
    }
}

/**
 * Depois de religar a rede, espera até o anfitrião responder sem falhas durante
 * `REDE_ESTAVEL_MS` seguidos (no máximo `ESPERA_PELA_REDE_MS`). Ao sair do modo de avião o
 * emulador liga primeiro os dados móveis e, segundos depois, o Wi-Fi, que passa a ser a rede
 * principal; um pedido feito nessa troca falha.
 *
 * Cada tentativa tem um prazo total estrito (`LIMITE_DA_TENTATIVA_MS`), cortado ao tempo que
 * falta, e uma resposta depois do prazo total não conta. Se o anfitrião não
 * estabilizar, falha com a causa da última tentativa falhada (código HTTP ou exceção da rede) e
 * quantas houve.
 */
fun esperarPeloAnfitriao() {
    val limite = SystemClock.uptimeMillis() + ESPERA_PELA_REDE_MS
    var respondeDesde: Long? = null
    var ultimaFalha: String? = null
    var tentativas = 0
    while (true) {
        val restante = limite - SystemClock.uptimeMillis()
        if (restante <= 0) {
            throw AssertionError(
                "O anfitrião (${AnfitriaoDeTeste.canal}/estado) não respondeu de forma estável " +
                    "${REDE_ESTAVEL_MS / 1000} s seguidos em ${ESPERA_PELA_REDE_MS / 1000} s " +
                    "depois de religar a rede ($tentativas tentativas; última falha: " +
                    "${ultimaFalha ?: "nenhuma"})."
            )
        }
        // Aqui a falha é esperada (a rede ainda está a voltar): guarda-se para a mostrar no fim.
        val falha = AnfitriaoDeTeste.sondarEstado(minOf(LIMITE_DA_TENTATIVA_MS, restante))
        tentativas++
        val agora = SystemClock.uptimeMillis()
        if (falha != null) {
            respondeDesde = null
            ultimaFalha = falha
        } else if (agora <= limite) {
            // Só conta uma resposta dentro do prazo total; depois dele, o ciclo falha no início.
            respondeDesde = respondeDesde ?: agora
            if (agora - respondeDesde >= REDE_ESTAVEL_MS) return
        }
        // Pausa entre tentativas, sem passar do prazo total (esgotado, o ciclo falha logo).
        val pausa = minOf(250L, limite - SystemClock.uptimeMillis())
        if (pausa > 0) Thread.sleep(pausa)
    }
}
