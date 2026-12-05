package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableSharedFlow

/** Avisa os ecrãs de participações e notificações de que devem recarregar. */
object EventosPedido {
    val alteracoes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/**
 * Mantém a ligação ao hub enquanto houver sessão (a rede está em `HubTempoReal`, na camada
 * `data`). Uma sessão nova (outro token) recomeça a ligação com um bilhete novo.
 */
@Composable fun LigacaoTempoReal() {
    val app = appAtual()
    val sessaoAtual by app.sessao.estado.collectAsStateWithLifecycle()
    LaunchedEffect(sessaoAtual?.accessToken) {
        if (sessaoAtual != null) {
            app.tempoReal.manterLigado { EventosPedido.alteracoes.tryEmit(Unit) }
        }
    }
}
