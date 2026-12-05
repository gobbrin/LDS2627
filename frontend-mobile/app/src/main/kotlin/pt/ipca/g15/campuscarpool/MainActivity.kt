package pt.ipca.g15.campuscarpool
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.PedidosFirebaseService
import pt.ipca.g15.campuscarpool.domain.model.LigacaoApp
import pt.ipca.g15.campuscarpool.ui.AppNavigation
import pt.ipca.g15.campuscarpool.ui.CampusTheme
import pt.ipca.g15.campuscarpool.ui.FabricaViewModels
import pt.ipca.g15.campuscarpool.ui.autenticacao.LoginViewModel

/** Única atividade: monta a navegação e trata as ligações externas e o toque num push. */
class MainActivity : ComponentActivity() {
    private lateinit var login: LoginViewModel

    // Monta a navegação Compose com a sessão e a conectividade.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as CampusCarpoolApplication).container
        val fabrica = FabricaViewModels(
            container.sessao,
            container.autenticacao,
            container.perfil,
            container.viagens
        )
        login = ViewModelProvider(this, fabrica)[LoginViewModel::class.java]
        // Ao recriar a atividade, a ligação recebida já foi tratada.
        if (savedInstanceState == null) abrirLigacao(intent)
        setContent {
            CampusTheme {
                AppNavigation(login, container.conectividade.online, fabrica)
            }
        }
    }

    // Processa uma nova ligação ou um toque numa notificação quando a atividade já está aberta.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        abrirLigacao(intent)
    }

    /**
     * Trata a ligação `campuscarpool://` ou o toque numa notificação push: o push abre a viagem
     * do `viagemId` (destino `viagem/{id}`) e marca a notificação como lida.
     */
    private fun abrirLigacao(intent: Intent) {
        LigacaoApp.interpretar(intent.dataString)?.let(login::abrirLigacao)
        intent.getStringExtra(PedidosFirebaseService.EXTRA_VIAGEM)?.let {
            login.abrirLigacao(LigacaoApp.Viagem(it))
        }
        marcarNotificacaoLida(intent)
    }

    /** Ao tocar num push, marca a notificação como lida (`PUT /notificacoes/{id}/ler`, I112). */
    private fun marcarNotificacaoLida(intent: Intent) {
        val id = idDaNotificacao(intent) ?: return
        val container = (application as CampusCarpoolApplication).container
        if (container.sessao.obterToken() == null) return
        lifecycleScope.launch { ErrosApi.executarSemCorpo { container.comunidadeApi.ler(id) } }
    }
}

/**
 * Id da notificação do push que vem no `Intent`, só se for um GUID; senão null. A atividade é
 * exportada: outra app pode mandar um texto qualquer, que daria um pedido inútil à API (o
 * `viagemId` é validado da mesma forma na navegação).
 */
internal fun idDaNotificacao(intent: Intent): String? {
    val id = intent.getStringExtra(PedidosFirebaseService.EXTRA_NOTIFICACAO) ?: return null
    return if (LigacaoApp.eGuid(id)) id else null
}
