package pt.ipca.g15.campuscarpool.data.remote
import com.google.gson.JsonParser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import retrofit2.Response

/**
 * Pedidos à API com tratamento de erros num só sítio. A API responde sempre `{ "erro": "…" }`
 * (contrato da I112); só o 401 por falta de sessão vem sem corpo.
 */
object ErrosApi {
    /**
     * Converte uma resposta de erro numa `Falha` com o texto a mostrar. Nos 4xx e nas falhas dos
     * mapas (502, 503, 504) mostra o texto da API; nos restantes 5xx, ou sem `{ erro }` (401 sem
     * corpo, HTML de um proxy), mostra uma mensagem genérica, para nunca expor detalhes internos.
     */
    fun resposta(status: Int, corpo: String?): Resultado.Falha {
        val mostraTextoDaApi = status in 400..499 || status in setOf(502, 503, 504)
        val texto = if (mostraTextoDaApi) lerCampoErro(corpo) else null
        return Resultado.Falha(texto?.take(500) ?: mensagemGenerica(status), status)
    }

    /** Texto a mostrar quando a API não envia `{ erro }` (ou não o deve mostrar). */
    fun mensagemGenerica(status: Int): String = when (status) {
        400 -> "Confirma os dados introduzidos e tenta novamente."
        401 -> "A sessão não é válida. Inicia sessão novamente."
        403 -> "Não tens autorização. Confirma se a conta está confirmada."
        404 -> "A informação pedida não está disponível."
        409 -> "A operação entra em conflito com o estado atual. Atualiza e tenta novamente."
        429 -> "Demasiados pedidos. Aguarda um momento e tenta novamente."
        503 -> "O serviço está temporariamente indisponível. Tenta novamente mais tarde."
        else -> "Não foi possível concluir a operação. Tenta novamente mais tarde."
    }

    /** Lê o texto de `{ "erro": "…" }`; null se o corpo não tiver essa forma ou estiver vazio. */
    private fun lerCampoErro(corpo: String?): String? {
        if (corpo.isNullOrBlank()) return null
        return try {
            val erro = JsonParser.parseString(corpo).asJsonObject.get("erro")
            val ehTexto = erro != null && erro.isJsonPrimitive && erro.asJsonPrimitive.isString
            if (ehTexto) erro.asString.takeIf { it.isNotBlank() } else null
        } catch (_: Exception) {
            // Corpo que não é JSON (por exemplo, HTML de um proxy) ou não é um objeto.
            null
        }
    }

    /**
     * Faz o pedido e devolve `Sucesso` com o corpo, ou `Falha` com o texto a mostrar (erro da API,
     * sem rede, ou resposta que não se consegue ler).
     */
    suspend fun <T> executar(pedido: suspend () -> Response<T>): Resultado<T> = tentar(pedido) {
        it.body()?.let { corpo -> Resultado.Sucesso(corpo) }
            ?: Resultado.Falha("O servidor devolveu uma resposta incompleta.")
    }

    /** Para respostas sem corpo (202, 204): o Retrofit devolve `body()` nulo num 204. */
    suspend fun executarSemCorpo(pedido: suspend () -> Response<Unit>): Resultado<Unit> =
        tentar(pedido) { Resultado.Sucesso(Unit) }

    /** Corre o pedido e trata o código HTTP, a falta de rede e as respostas ilegíveis. */
    private suspend fun <T, R> tentar(
        pedido: suspend () -> Response<T>,
        sucesso: (Response<T>) -> Resultado<R>
    ): Resultado<R> = try {
        val resposta = pedido()
        if (!resposta.isSuccessful) {
            resposta(resposta.code(), resposta.errorBody()?.use { it.string() })
        } else {
            sucesso(resposta)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        Resultado.Falha(
            "Não foi possível contactar o servidor. Verifica a ligação e tenta novamente."
        )
    } catch (_: Exception) {
        Resultado.Falha("Não foi possível interpretar a resposta. Tenta novamente.")
    }
}
