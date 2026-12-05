package pt.ipca.g15.campuscarpool.data.remote
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Indica se há rede (`online`), para o aviso «Sem ligação» no topo dos ecrãs.
 *
 * @param aoMudarDeRede chamado quando a rede por omissão muda ou se perde. O `AppContainer` usa-o
 *   para fechar as ligações HTTP paradas: uma ligação aberta na rede anterior pode ficar sem
 *   resposta, e o pedido seguinte esperaria o prazo de leitura inteiro (30 s) antes de falhar.
 */
class ConnectivityMonitor(context: Context, private val aoMudarDeRede: () -> Unit = {}) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val estado = MutableStateFlow(
        validada(manager.getNetworkCapabilities(manager.activeNetwork))
    )
    val online = estado.asStateFlow()

    // Devolve verdadeiro quando o Android já confirmou acesso à Internet nessa rede.
    private fun validada(caps: NetworkCapabilities?) =
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    // Usa os dados recebidos: consultar o ConnectivityManager dentro do callback dá valores
    // desatualizados. O onCapabilitiesChanged chega sempre depois do onAvailable.
    // O callback segue a rede por omissão (a que a aplicação usa). O onAvailable chega com cada
    // rede nova por omissão (a passagem de Wi-Fi para dados móveis pode chegar só por ele) e ainda
    // pouco depois do registo, se já houver rede: esse primeiro aviso também avisa o AppContainer,
    // e fechar as ligações paradas não tem efeito se ainda não houver nenhuma.
    // O onLost refere-se à última rede por omissão anunciada: chega quando se perde sem substituta.
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            aoMudarDeRede()
        }
        override fun onLost(network: Network) {
            estado.value = false
            aoMudarDeRede()
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            estado.value = validada(caps)
        }
    }
    init {
        manager.registerDefaultNetworkCallback(callback)
    }
}
