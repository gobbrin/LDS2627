package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.PaginaHistorico
import pt.ipca.g15.campuscarpool.data.remote.PedidoHistorico
import pt.ipca.g15.campuscarpool.data.remote.TotaisHistorico
import pt.ipca.g15.campuscarpool.data.remote.ViagemHistorico
import pt.ipca.g15.campuscarpool.ui.Subtitulo
import pt.ipca.g15.campuscarpool.ui.Titulo
import pt.ipca.g15.campuscarpool.ui.viagens.rotuloEstado

/**
 * Histórico pessoal (F009, I084): viagens como condutor e como passageiro, pedidos efetuados e
 * recebidos, notificações e avisos, só do próprio utilizador (RF-F009-07) e com as viagens que
 * já não estão ativas (RF-F009-08). A API devolve a mesma página das seis listas.
 */
class HistoricoVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Página mostrada, ou null até ao primeiro pedido. */
    var historico by mutableStateOf<PaginaHistorico?>(null)
        private set

    /** Número da página mostrada (a contar de 1). */
    var pagina by mutableIntStateOf(1)
        private set

    /** Lê a página `p` (por omissão, a atual). */
    fun carregar(p: Int = pagina) = tarefa {
        historico = obter { api.historico(p) } ?: return@tarefa
        pagina = p
    }

    /** Há página seguinte se alguma das seis listas tiver mais elementos do que os já vistos. */
    val haSeguinte: Boolean
        get() {
            val totais = historico?.totais ?: return false
            return maiorTotal(totais) > pagina * ComunidadeApi.TAMANHO_HISTORICO
        }

    /** O maior dos seis totais: é ele que diz quantas páginas há. */
    private fun maiorTotal(t: TotaisHistorico): Int = maxOf(
        maxOf(t.viagensComoCondutor, t.viagensComoPassageiro),
        maxOf(t.pedidosEfetuados, t.pedidosRecebidos),
        maxOf(t.notificacoes, t.avisos)
    )
}

/**
 * Separador «Histórico». Cada viagem e cada pedido abre o detalhe da viagem (`abrirViagem`),
 * onde uma viagem concluída permite avaliar os participantes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoricoScreen(
    abrirViagem: (String) -> Unit,
    vm: HistoricoVm = obterVm { HistoricoVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    LaunchedEffect(Unit) { vm.carregar() }
    Titulo("Histórico")
    Estado(vm)
    Botao("Atualizar histórico", !vm.ocupado) { vm.carregar() }
    val h = vm.historico ?: return
    // Cada lista tem um subtítulo que é cabeçalho para o TalkBack e, vazia, diz-se (UC-F009 A1,
    // RC27-05; achado novo do 54).
    Lista("Viagens como condutor", h.viagensComoCondutor.orEmpty()) {
        ViagemDoHistorico(it, abrirViagem)
    }
    Lista("Viagens como passageiro", h.viagensComoPassageiro.orEmpty()) {
        ViagemDoHistorico(it, abrirViagem)
    }
    Lista("Pedidos efetuados", h.pedidosEfetuados.orEmpty()) { PedidoDoHistorico(it, abrirViagem) }
    Lista("Pedidos recebidos", h.pedidosRecebidos.orEmpty()) { PedidoDoHistorico(it, abrirViagem) }
    Lista("Notificações", h.notificacoes.orEmpty()) { n ->
        Bloco {
            Text(n.titulo)
            Text(n.conteudo)
            Text(dataPt(n.criadaEm))
        }
    }
    Lista("Avisos", h.avisos.orEmpty()) { a ->
        Bloco {
            Text(a.conteudo)
            Text(dataPt(a.criadoEm))
        }
    }
    // FlowRow: com o texto ampliado, «Seguinte» passa para a linha seguinte (RC27-14).
    FlowRow {
        Botao("Anterior", !vm.ocupado && vm.pagina > 1) { vm.carregar(vm.pagina - 1) }
        Botao("Seguinte", !vm.ocupado && vm.haSeguinte) { vm.carregar(vm.pagina + 1) }
    }
}

/**
 * Uma lista do histórico: o `titulo` como subtítulo (cabeçalho para o TalkBack) e cada elemento
 * desenhado por `item`; sem elementos, «Sem registos nesta página.» (RC27-05). Serve as seis listas.
 */
@Composable
private fun <T> Lista(titulo: String, elementos: List<T>, item: @Composable (T) -> Unit) {
    Subtitulo(titulo)
    if (elementos.isEmpty()) Text(SEM_REGISTOS)
    for (e in elementos) item(e)
}

/** Texto de uma lista vazia do histórico (como o web nas páginas seguintes, RC27-D2). */
const val SEM_REGISTOS = "Sem registos nesta página."

/**
 * Uma viagem do histórico: percurso, partida, estado e botão para abrir o detalhe. Nas viagens
 * como passageiro mostra também o estado da participação, para uma cancelada não parecer igual
 * a uma aceite (RF-F009-03, RC27-01).
 */
@Composable
private fun ViagemDoHistorico(v: ViagemHistorico, abrirViagem: (String) -> Unit) {
    Bloco {
        TextoComSeta("${v.origem} → ${v.destino}")
        // Estado em português, com acento («Concluída»), como no web (RC27-11).
        Text("${dataPt(v.partidaEm)} · ${rotuloEstado(v.estado)}")
        v.estadoParticipacao?.let { Text("Participação: $it") }
        Botao("Abrir viagem") { abrirViagem(v.id) }
    }
}

/** Um pedido do histórico: viagem, estado e pontos (null = extremo da viagem, P-20). */
@Composable
private fun PedidoDoHistorico(p: PedidoHistorico, abrirViagem: (String) -> Unit) {
    Bloco {
        TextoComSeta("${p.origem} → ${p.destino} · ${p.estado}")
        TextoComSeta(
            "${p.pontoRecolha ?: "origem da viagem"} → ${p.pontoDestino ?: "destino da viagem"}"
        )
        p.viagemId?.takeIf { it.isNotBlank() }?.let { viagemId ->
            Botao("Abrir viagem") { abrirViagem(viagemId) }
        }
    }
}
