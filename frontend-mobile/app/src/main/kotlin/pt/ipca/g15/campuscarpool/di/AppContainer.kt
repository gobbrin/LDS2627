package pt.ipca.g15.campuscarpool.di
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pt.ipca.g15.campuscarpool.BuildConfig
import pt.ipca.g15.campuscarpool.data.remote.ApiFactory
import pt.ipca.g15.campuscarpool.data.remote.ApiService
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ConnectivityMonitor
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.HubTempoReal
import pt.ipca.g15.campuscarpool.data.remote.PushGestor
import pt.ipca.g15.campuscarpool.data.repository.AutenticacaoRepository
import pt.ipca.g15.campuscarpool.data.repository.PerfilRepository
import pt.ipca.g15.campuscarpool.data.repository.ViagemRepository
import pt.ipca.g15.campuscarpool.data.session.AndroidSessionStore
import pt.ipca.g15.campuscarpool.data.session.SessaoManager
/** Dependências da aplicação, criadas uma vez (sessão, APIs, repositórios, push, tempo real). */
class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val url = ApiFactory.validarUrl(BuildConfig.API_BASE_URL, BuildConfig.DEBUG)
    val sessao = SessaoManager(AndroidSessionStore(context), url.toString(), scope)

    // Um só cliente HTTP para os dois serviços (uma pool de ligações).
    private val cliente = ApiFactory.cliente(url, sessao)
    private val api = ApiFactory.criarServico(url, cliente, ApiService::class.java)
    val comunidadeApi = ApiFactory.criarServico(url, cliente, ComunidadeApi::class.java)
    val autenticacao =
        AutenticacaoRepository(api, sessao) {
            context.getSharedPreferences("push", Context.MODE_PRIVATE).getString("token", null)
        }
    val perfil = PerfilRepository(api)
    val viagens = ViagemRepository(api)

    // Quando a rede muda, fecha as ligações paradas da pool: as da rede anterior podem ficar sem
    // resposta, e o pedido seguinte esperaria 30 s em vez de abrir uma ligação nova (RNF-USA-02).
    val conectividade = ConnectivityMonitor(context) { cliente.connectionPool.evictAll() }
    val push = PushGestor(context, sessao, comunidadeApi)

    /** Hub de tempo real com bilhete (contrato da I112); só liga enquanto houver sessão. */
    val tempoReal = HubTempoReal(
        BuildConfig.API_BASE_URL,
        { ErrosApi.executar { comunidadeApi.bilheteHub() } },
        { sessao.obterToken() != null }
    )
}
