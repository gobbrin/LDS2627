package pt.ipca.g15.campuscarpool.data.remote

import com.google.gson.JsonObject
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import com.microsoft.signalr.TransportEnum
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import pt.ipca.g15.campuscarpool.domain.model.Resultado

/** Eventos do hub que mudam os pedidos e obrigam a recarregar os ecrãs (RF-F006). */
val EVENTOS_DO_HUB = listOf("PedidoRecebido", "PedidoAceite", "PedidoRejeitado")

/**
 * Tempo máximo, em segundos, para abrir ou fechar a ligação ao hub. Sem rede, o cliente SignalR
 * pode ficar à espera sem fim; com o limite, o ciclo de `manterLigado` volta a tentar mais tarde.
 */
const val LIMITE_DA_LIGACAO_S = 10L

/**
 * Ligação aberta ao hub. Interface pequena para os testes trocarem o SignalR por um falso.
 * `iniciar` e `parar` bloqueiam: chamam-se sempre fora do fio principal (despachante `io`).
 */
interface LigacaoHub {
    /** Liga ao hub; bloqueia até ficar ligado ou lança uma exceção. */
    fun iniciar()

    /** Verdadeiro enquanto a ligação estiver aberta. */
    fun ligada(): Boolean

    /** Fecha a ligação (sem erro se já estiver fechada). */
    fun parar()
}

/**
 * Tempo real dos pedidos (hub `/hubs/pedidos`), conforme o contrato da I112:
 * 1) pede um bilhete de uso único em `POST /autenticacao/bilhete-hub`;
 * 2) liga com `?bilhete=` em WebSocket, sem negociação (o JWT nunca vai no endereço);
 * 3) cada religação pede um bilhete novo;
 * 4) sem sessão (logout ou 401 ao pedir o bilhete, que termina a sessão) deixa de religar.
 *
 * @param raizApi endereço da API, terminado em `/api/v1/` (o hub fica na raiz do servidor).
 * @param pedirBilhete pede o bilhete à API.
 * @param temSessao diz se ainda há sessão local.
 * @param abrir cria a ligação para um endereço; por omissão, o cliente SignalR.
 * @param intervaloMs tempo entre verificações da ligação.
 * @param io onde corre a ligação, que bloqueia (nos testes, o despachante do teste).
 */
class HubTempoReal(
    private val raizApi: String,
    private val pedirBilhete: suspend () -> Resultado<BilheteHub>,
    private val temSessao: () -> Boolean,
    private val abrir: (endereco: String, aoEvento: () -> Unit) -> LigacaoHub = ::ligacaoSignalR,
    private val intervaloMs: Long = 10_000,
    private val io: CoroutineDispatcher = Dispatchers.IO
) {
    /**
     * Mantém a ligação aberta enquanto houver sessão e a coroutine estiver ativa; a cada evento
     * do hub (e logo depois de ligar) chama `aoEvento`. Ao terminar, fecha a ligação.
     * Corre no fio principal (é chamado por um `LaunchedEffect`), por isso o fecho da ligação
     * caída também passa para o despachante `io`: bloqueado, prenderia o ecrã.
     */
    suspend fun manterLigado(aoEvento: () -> Unit) {
        var ligacao: LigacaoHub? = null
        try {
            while (currentCoroutineContext().isActive && temSessao()) {
                if (ligacao?.ligada() != true) {
                    val caida = ligacao
                    if (caida != null) withContext(io) { caida.parar() }
                    ligacao = ligarComBilheteNovo(aoEvento)
                }
                delay(intervaloMs)
            }
        } finally {
            withContext(NonCancellable + io) { ligacao?.parar() }
        }
    }

    /** Pede um bilhete e liga com ele; devolve null se o bilhete ou a ligação falharem. */
    private suspend fun ligarComBilheteNovo(aoEvento: () -> Unit): LigacaoHub? {
        val bilhete = pedirBilhete() as? Resultado.Sucesso ?: return null
        val ligacao = abrir(enderecoDoHub(raizApi, bilhete.valor.bilhete), aoEvento)
        return try {
            withContext(io) { ligacao.iniciar() }
            // Pode ter havido alterações enquanto estava desligado: os ecrãs recarregam.
            aoEvento()
            ligacao
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Tenta de novo no ciclo seguinte; o botão «Atualizar» dos ecrãs continua disponível.
            null
        }
    }
}

/** Endereço do hub com o bilhete: `https://servidor/hubs/pedidos?bilhete=...`. */
fun enderecoDoHub(raizApi: String, bilhete: String): String =
    URI(raizApi).resolve("/hubs/pedidos").toString() +
        "?bilhete=" + URLEncoder.encode(bilhete, Charsets.UTF_8.name())

/**
 * Ligação real com o cliente SignalR: só WebSocket, sem negociação, como pede o backend. Abrir e
 * fechar esperam no máximo `LIMITE_DA_LIGACAO_S` segundos.
 */
private fun ligacaoSignalR(endereco: String, aoEvento: () -> Unit): LigacaoHub {
    val conexao = HubConnectionBuilder.create(endereco)
        .withTransport(TransportEnum.WEBSOCKETS)
        .shouldSkipNegotiate(true)
        .build()
    EVENTOS_DO_HUB.forEach { nome ->
        conexao.on(nome, { _: JsonObject -> aoEvento() }, JsonObject::class.java)
    }
    return object : LigacaoHub {
        // Espera pela ligação ao hub no máximo LIMITE_DA_LIGACAO_S segundos. Se o prazo acabar sem ligar,
        // lança TimeoutException; um erro da própria ligação sai com a exceção do cliente SignalR.
        override fun iniciar() {
            // blockingAwait com limite devolve false se o tempo acabar sem ligar.
            val ligou = conexao.start().blockingAwait(LIMITE_DA_LIGACAO_S, TimeUnit.SECONDS)
            if (!ligou) {
                // Desiste da tentativa (sem esperar), para não ficar uma ligação perdida.
                conexao.stop()
                throw TimeoutException("O hub não respondeu a tempo.")
            }
        }

        override fun ligada() = conexao.connectionState == HubConnectionState.CONNECTED

        override fun parar() {
            // O fecho não tem resultado a tratar: se falhar ou demorar, a ligação é abandonada.
            runCatching { conexao.stop().blockingAwait(LIMITE_DA_LIGACAO_S, TimeUnit.SECONDS) }
        }
    }
}
