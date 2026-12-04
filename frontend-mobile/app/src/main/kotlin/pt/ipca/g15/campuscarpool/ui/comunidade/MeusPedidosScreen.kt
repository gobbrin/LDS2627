package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.PedidoHistorico
import pt.ipca.g15.campuscarpool.domain.model.pedidoCancelavel
import pt.ipca.g15.campuscarpool.ui.CINZENTO_TEXTO
import pt.ipca.g15.campuscarpool.ui.LinhaComDoisNos

/**
 * «Os meus pedidos» (RF-F004-14 a RF-F004-16, RF-F009-01): os pedidos de participação efetuados
 * pelo utilizador, lidos do histórico página a página, e o cancelamento de um pedido pendente ou
 * aceite antes da partida (só o passageiro cancela, AD-001). Dentro de uma viagem o pedido do próprio vem no
 * detalhe (`minhaParticipacao`), por isso esta lista só existe no separador da comunidade.
 */
class MeusPedidosVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Pedidos efetuados pelo utilizador (todas as páginas já lidas do histórico). */
    var meus by mutableStateOf(emptyList<PedidoHistorico>())
        private set

    /** Última página do histórico lida e total de pedidos efetuados (para o botão «Mais»). */
    var paginaMeus by mutableIntStateOf(0)
        private set
    var totalMeus by mutableIntStateOf(0)
        private set

    /** Há mais pedidos no histórico do que os já mostrados. */
    val haMaisPedidos get() = meus.size < totalMeus

    /** Lê a primeira página dos pedidos. */
    fun carregar() = tarefa { lerPagina(1) }

    /** Acrescenta a página seguinte do histórico. */
    fun maisPedidos() = tarefa { lerPagina(paginaMeus + 1) }

    /**
     * Cancela o pedido `pedido` (RF-F004-15, RF-F004-16). Se correr bem, relê a primeira página.
     */
    fun cancelar(pedido: String) = tarefa {
        if (executar { api.decidir(pedido, "cancelar") }) lerPagina(1)
    }

    /**
     * Evento do hub (`EventosPedido`): relê sem o indicador «ocupado» todas as páginas já lidas,
     * para os pedidos mostrados com «Mais pedidos» não desaparecerem a cada evento.
     */
    fun recarregarEmFundo() {
        viewModelScope.launch { relerPaginasLidas() }
    }

    /** Lê a página `pagina`: a página 1 substitui a lista; as seguintes acrescentam. */
    private suspend fun lerPagina(pagina: Int) {
        val resposta = obter { api.historico(pagina, ComunidadeApi.TAMANHO_HISTORICO) } ?: return
        val novos = resposta.pedidosEfetuados.orEmpty()
        meus = if (pagina == 1) novos else meus + novos
        paginaMeus = pagina
        totalMeus = resposta.totais.pedidosEfetuados
    }

    /**
     * Lê de novo as páginas 1 até à última já lida e só no fim substitui a lista (sem a encolher
     * a meio). Se um pedido falhar, fica a lista que estava.
     */
    private suspend fun relerPaginasLidas() {
        val ultima = maxOf(paginaMeus, 1)
        val lidos = mutableListOf<PedidoHistorico>()
        var total = totalMeus
        for (pagina in 1..ultima) {
            val resposta =
                obter { api.historico(pagina, ComunidadeApi.TAMANHO_HISTORICO) } ?: return
            lidos += resposta.pedidosEfetuados.orEmpty()
            total = resposta.totais.pedidosEfetuados
        }
        meus = lidos
        totalMeus = total
        paginaMeus = ultima
    }
}

/**
 * Lista «Os meus pedidos», no separador «Participações» da comunidade (UC-F004-06). Cada pedido
 * (`PedidoDaLista`, desenho A) mostra a hora e o percurso em linha, o estado, a data e hora da
 * viagem e os pontos indicados, e abre a viagem (RC24-02: dois pedidos para o mesmo percurso
 * distinguem-se pela data). Recarrega em fundo quando chega um evento de tempo real
 * (`EventosPedido`).
 *
 * @param abrirViagem recebe o id da viagem do pedido e abre o detalhe (`viagem/{id}`).
 */
@Composable
fun MeusPedidosScreen(
    abrirViagem: (String) -> Unit,
    vm: MeusPedidosVm = obterVm { MeusPedidosVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    LaunchedEffect(Unit) {
        vm.carregar()
        EventosPedido.alteracoes.collect { vm.recarregarEmFundo() }
    }
    // Pedido à espera de confirmação do cancelamento (null = sem diálogo).
    var aCancelar by remember { mutableStateOf<PedidoHistorico?>(null) }

    // RC28-12: o título do separador é um cabeçalho para o TalkBack.
    Text(
        "Os meus pedidos",
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium
    )
    Estado(vm)
    Botao("Atualizar os meus pedidos", !vm.ocupado) { vm.carregar() }
    // Desenho A (A3): cada pedido numa linha, separados por um traço, sem cartões.
    vm.meus.forEachIndexed { i, p ->
        if (i > 0) HorizontalDivider()
        PedidoDaLista(p, !vm.ocupado, abrirViagem) { aCancelar = p }
    }
    if (vm.haMaisPedidos) {
        Botao("Mais pedidos", !vm.ocupado) { vm.maisPedidos() }
    }

    // O diálogo nomeia o percurso e a data, para não se cancelar o pedido errado (RC24-02).
    aCancelar?.let { pedido ->
        Confirmacao(
            "cancelar",
            alvo = "o pedido para a viagem ${pedido.origem} → ${pedido.destino} " +
                "de ${dataPt(pedido.partidaEm)}",
            confirmar = {
                aCancelar = null
                vm.cancelar(pedido.id)
            },
            cancelar = { aCancelar = null }
        )
    }
}

/**
 * Um pedido de «Os meus pedidos» (desenho A, como o W4 do web): a hora à esquerda e, à direita,
 * a origem e o destino em linha com dois nós, o estado num distintivo, a data da partida, os
 * pontos indicados no pedido (UC-F004-06), «Abrir viagem» e, se ainda se pode, «Cancelar».
 * Um pedido rejeitado ou cancelado (`pedidoFechado`) fica com a hora, a linha e os locais a
 * cinzento, sem transparência, para o texto manter o contraste; o estado continua escrito.
 * Recebe o pedido, se os botões de ação estão ativos, o que fazer ao abrir a viagem (id da
 * viagem) e ao pedir para cancelar (abre a confirmação).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PedidoDaLista(
    p: PedidoHistorico,
    ativo: Boolean,
    abrirViagem: (String) -> Unit,
    cancelar: () -> Unit
) {
    val fechado = pedidoFechado(p.estado)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // A coluna da hora cresce com o texto ampliado, em vez de partir a hora.
        Text(
            horaPt(p.partidaEm),
            Modifier.widthIn(min = 56.dp),
            color = if (fechado) CINZENTO_TEXTO else Color.Unspecified,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinhaComDoisNos(p.origem, p.destino, apagada = fechado)
            // FlowRow: com o texto ampliado, a data passa para baixo do estado.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DistintivoDoEstado(p.estado)
                Text("Partida: ${dataPt(p.partidaEm)}")
            }
            // Pontos indicados no pedido; null é o extremo da viagem (P-20).
            TextoComSeta(
                "Pontos: ${p.pontoRecolha ?: "origem da viagem"} → " +
                    (p.pontoDestino ?: "destino da viagem")
            )
            p.viagemId?.takeIf { it.isNotBlank() }?.let { viagemId ->
                BotaoSecundario("Abrir viagem") { abrirViagem(viagemId) }
            }
            // Pendente, ou aceite antes da partida (RF-F004-16): a mesma regra do detalhe.
            if (p.id.isNotBlank() && pedidoCancelavel(p.estado, p.partidaEm)) {
                BotaoSecundario("Cancelar", ativo) { cancelar() }
            }
        }
    }
}

/**
 * Estado do pedido num distintivo de fundo claro e cantos redondos, como o `app-estado-badge` do
 * web («Pendente», «Aceite», «Rejeitada», «Cancelada», tal como vêm da API).
 */
@Composable
private fun DistintivoDoEstado(estado: String) {
    Text(
        estado,
        Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold
    )
}

/** Fundo do distintivo do estado, o mesmo do web (`.estado`, `#eceee7`). */

/**
 * Verdadeiro se o pedido já não conta (rejeitado ou cancelado): em «Os meus pedidos» aparece a
 * cinzento (desenho A, como o `.pedido-fechado` do W4 do web). Recebe o estado da API.
 */
fun pedidoFechado(estado: String): Boolean = estado == "Rejeitada" || estado == "Cancelada"

/**
 * Diálogo «Confirmas que pretendes <ação> <alvo>?» (cancelar, aceitar, rejeitar).
 *
 * @param alvo o que se decide; por omissão «esta participação» (dentro do detalhe da viagem já se
 *   sabe qual é).
 */
@Composable
internal fun Confirmacao(
    acao: String,
    confirmar: () -> Unit,
    cancelar: () -> Unit,
    alvo: String = "esta participação"
) {
    AlertDialog(
        onDismissRequest = cancelar,
        title = { Text("Confirmar decisão") },
        text = { Text("Confirmas que pretendes $acao $alvo?") },
        confirmButton = { TextButton(onClick = confirmar) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = cancelar) { Text("Voltar") } }
    )
}
