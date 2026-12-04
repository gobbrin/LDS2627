package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Botão de um separador. O escolhido continua desativado (o mesmo aspeto de sempre), mas para o
 * TalkBack é «separador, selecionado» e não «botão, desativado» (RC28-14); os outros são
 * separadores por escolher. Recebe o nome, se está escolhido e o que fazer ao tocar.
 */
@Composable
fun Separador(nome: String, escolhido: Boolean, escolher: () -> Unit) {
    val semantica = if (escolhido) {
        // Substitui a semântica do botão desativado (que o TalkBack leria como «desativado»).
        Modifier.clearAndSetSemantics {
            contentDescription = nome
            role = Role.Tab
            selected = true
        }
    } else {
        Modifier.semantics {
            role = Role.Tab
            selected = false
        }
    }
    FilterChip(
        selected = escolhido,
        onClick = escolher,
        enabled = !escolhido,
        modifier = semantica,
        label = { Text(nome) }
    )
}

/** Separadores do destino «comunidade», pela ordem dos botões. */
val SEPARADORES_COMUNIDADE =
    listOf("Pesquisa", "Participações", "Mensagens", "Notificações", "Histórico")

/**
 * Destino «comunidade» (S08): um botão por separador e o ecrã do separador escolhido. O detalhe
 * da viagem, a conversa e o perfil público são destinos próprios da navegação (`abrirViagem`,
 * `abrirConversa`, `abrirPerfil`).
 */
@Composable
fun ComunidadeScreen(
    abrirViagem: (String) -> Unit,
    abrirConversa: (String, String) -> Unit,
    abrirPerfil: (String) -> Unit,
    selecao: MutableState<String> =
        rememberSaveable { mutableStateOf(SEPARADORES_COMUNIDADE.first()) }
) {
    var separador by selecao
    // Cada separador guarda o seu próprio estado (deslocamento e campos, como os da pesquisa):
    // ao voltar a um separador, encontra-se como se deixou, sem herdar o deslocamento de outro.
    val estadosDosSeparadores = rememberSaveableStateHolder()
    estadosDosSeparadores.SaveableStateProvider(separador) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // RC28-12: o título é um cabeçalho para o TalkBack.
            Text(
                "Campus Carpool",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (nome in SEPARADORES_COMUNIDADE) {
                    Separador(nome, separador == nome) { separador = nome }
                }
            }
            when (separador) {
                "Pesquisa" -> PesquisaScreen(abrirViagem, abrirPerfil)
                "Participações" -> MeusPedidosScreen(abrirViagem)
                "Mensagens" -> MensagensScreen(abrirConversa)
                "Notificações" -> NotificacoesScreen(abrirViagem, abrirConversa)
                "Histórico" -> HistoricoScreen(abrirViagem)
            }
        }
    }
}
