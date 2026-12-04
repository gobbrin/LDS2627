package pt.ipca.g15.campuscarpool.ui.inicio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import pt.ipca.g15.campuscarpool.R
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.model.ViagemDoCondutor
import pt.ipca.g15.campuscarpool.ui.CartaoCampus
import pt.ipca.g15.campuscarpool.ui.PercursoCampus
import pt.ipca.g15.campuscarpool.ui.Subtitulo

/**
 * Escolhe as viagens do resumo «Próximas viagens que ofereces» do início: só as que ainda não
 * partiram (a lista do condutor pode ter viagens ativas com a hora já passada), por ordem de
 * partida, no máximo `limite`. Uma data que não se consiga ler fica de fora.
 */
fun proximasViagens(
    viagens: List<ViagemDoCondutor>,
    agora: Instant = Instant.now(),
    limite: Int = 2
): List<ViagemDoCondutor> {
    // Hora de partida de uma viagem (a mesma leitura das datas da API); null se não for válida.
    fun partida(v: ViagemDoCondutor): Instant? = DataHoraFormatter.instanteDe(v.partidaEm)
    return viagens
        .filter { partida(it)?.isAfter(agora) == true }
        .sortedBy { partida(it) }
        .take(limite)
}

/**
 * Ecrã inicial: entrada e registo para visitantes; com sessão, a saudação, os atalhos para
 * pesquisar e criar viagens e o resumo das próximas viagens oferecidas (`proximasViagens`).
 */
@Composable fun InicioScreen(
    autenticado: Boolean,
    entrar: () -> Unit,
    registar: () -> Unit,
    perfil: () -> Unit,
    viagens: () -> Unit,
    sair: () -> Unit,
    ocupado: Boolean,
    pesquisar: () -> Unit = {},
    criarViagem: () -> Unit = {},
    nome: String? = null,
    proximas: List<ViagemDoCondutor> = emptyList(),
    resumoDisponivel: Boolean = false,
    mostrarAtalhoPerfil: Boolean = true
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Subtitulo(stringResource(R.string.app_name), MaterialTheme.typography.titleLarge)
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    if (autenticado) {
                        nome?.let { "Olá, ${it.substringBefore(' ')}!" }
                            ?: "A tua próxima viagem começa aqui"
                    } else {
                        stringResource(R.string.titulo_inicio)
                    },
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(stringResource(R.string.descricao_inicio))
            }
        }
        if (autenticado) {
            CartaoCampus {
                Text("Planear uma deslocação", style = MaterialTheme.typography.titleLarge)
                Button(onClick = pesquisar, modifier = Modifier.fillMaxWidth()) {
                    Text("Pesquisar viagens")
                }
                Button(onClick = criarViagem, modifier = Modifier.fillMaxWidth()) {
                    Text("Criar viagem")
                }
                TextButton(onClick = viagens) { Text(stringResource(R.string.minhas_viagens)) }
            }
            if (resumoDisponivel) {
                Text("Próximas viagens que ofereces", style = MaterialTheme.typography.titleLarge)
                if (proximas.isEmpty()) Text("Ainda não tens viagens ativas.")
                proximas.forEach { viagem ->
                    CartaoCampus {
                        PercursoCampus(viagem.origem, viagem.destino)
                        Text(DataHoraFormatter.formatar(viagem.partidaEm))
                    }
                }
            }
            if (mostrarAtalhoPerfil) {
                TextButton(onClick = perfil) {
                    Text(stringResource(R.string.perfil))
                }
            }
            TextButton(onClick = sair, enabled = !ocupado) {
                Text(stringResource(if (ocupado) R.string.a_terminar else R.string.sair))
            }
        } else {
            Button(onClick = registar, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.criar_conta))
            }
            TextButton(onClick = entrar) { Text(stringResource(R.string.entrar)) }
        }
    }
}
