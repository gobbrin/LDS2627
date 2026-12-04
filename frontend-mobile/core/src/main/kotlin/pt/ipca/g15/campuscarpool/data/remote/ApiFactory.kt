package pt.ipca.g15.campuscarpool.data.remote
import com.google.gson.GsonBuilder
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
import pt.ipca.g15.campuscarpool.domain.model.PaginaViagensDoCondutor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Cria os serviços Retrofit com o cliente HTTP da aplicação. */
object ApiFactory {
    private val gson = GsonBuilder()
        // Compatibilidade com arrays legados de viagens/conversas, histórico sem paginação e
        // coordenadas antigas de rota. Os ViewModels continuam a receber DTOs tipados.
        .registerTypeAdapter(
            PaginaViagensDoCondutor::class.java,
            PaginaViagensDoCondutorJsonAdapter()
        )
        .registerTypeAdapter(PaginaConversas::class.java, PaginaConversasJsonAdapter())
        .registerTypeAdapter(PaginaHistorico::class.java, PaginaHistoricoJsonAdapter())
        .registerTypeAdapter(PedidoHistorico::class.java, PedidoHistoricoJsonAdapter())
        .registerTypeAdapter(RotaDaViagem::class.java, RotaDaViagemJsonAdapter())
        .create()

    /**
     * Valida o endereço da API: tem de acabar em `/api/v1/`, sem credenciais nem query, e usar
     * HTTPS (HTTP só em desenvolvimento, para `localhost` ou para o emulador `10.0.2.2`).
     */
    fun validarUrl(valor: String, desenvolvimento: Boolean = false): HttpUrl {
        val url = valor.toHttpUrl()
        require(
            url.username.isEmpty() &&
                url.password.isEmpty() &&
                url.query == null &&
                url.fragment == null &&
                url.encodedPath == "/api/v1/"
        ) { "Endereço da API inválido." }
        require(
            url.isHttps ||
                (desenvolvimento && url.host in setOf("localhost", "127.0.0.1", "10.0.2.2"))
        ) {
            "Usa HTTPS para o backend."
        }
        return url
    }

    /**
     * Cliente HTTP da aplicação: token da sessão nos pedidos privados, fim de sessão num 401 e
     * sem seguir redireções. Cria-se uma vez e serve todos os serviços (uma só pool).
     */
    fun cliente(url: HttpUrl, sessao: SessaoManager): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        // Uma redireção podia levar o token para outro endereço: não se segue nenhuma.
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(AuthInterceptor(url, sessao))
        .addInterceptor(ErroInterceptor(url, sessao))
        .build()

    /** Cria qualquer interface Retrofit (ApiService, ComunidadeApi) sobre o `cliente` dado. */
    fun <T> criarServico(url: HttpUrl, cliente: OkHttpClient, tipo: Class<T>): T =
        Retrofit.Builder()
            .baseUrl(url)
            .client(cliente)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(tipo)
}

/** Verdadeiro se o endereço é da nossa API (mesmo esquema, máquina, porta e caminho base). */
internal fun pertenceApi(url: HttpUrl, base: HttpUrl) = url.scheme == base.scheme &&
    url.host == base.host &&
    url.port == base.port &&
    url.encodedPath.startsWith(base.encodedPath)

/**
 * Põe `Authorization: Bearer <token>` nos pedidos privados da nossa API; nunca envia o token
 * para outro endereço nem nos quatro pedidos públicos de autenticação.
 */
class AuthInterceptor(private val base: HttpUrl, private val sessao: SessaoManager) : Interceptor {
    // Havendo sessão, acrescenta «Authorization: Bearer» só aos pedidos da nossa API
    // que não sejam os quatro públicos de autenticação; os outros seguem sem token.
    override fun intercept(chain: Interceptor.Chain): Response {
        val pedido = chain.request()
        val publico =
            pedido.url.encodedPath.removePrefix(base.encodedPath) in
                setOf(
                    "autenticacao/login",
                    "autenticacao/registo",
                    "autenticacao/confirmar",
                    "autenticacao/reenviar-confirmacao"
                )
        val token = if (pertenceApi(pedido.url, base) && !publico) sessao.obterToken() else null
        if (token == null) return chain.proceed(pedido)
        return chain.proceed(pedido.newBuilder().header("Authorization", "Bearer $token").build())
    }
}

/**
 * Num 401 da nossa API termina a sessão, mas só se o token do pedido ainda for o atual
 * (`terminarSeToken`).
 */
class ErroInterceptor(private val base: HttpUrl, private val sessao: SessaoManager) : Interceptor {
    // Devolve a resposta tal como veio; num 401 da nossa API, termina
    // a sessão só se o token do pedido ainda for o da sessão atual.
    override fun intercept(chain: Interceptor.Chain): Response {
        val pedido = chain.request()
        val resposta = chain.proceed(pedido)
        if (resposta.code == 401 && pertenceApi(pedido.url, base)) {
            sessao.terminarSeToken(pedido.header("Authorization")?.removePrefix("Bearer "))
        }
        return resposta
    }
}
