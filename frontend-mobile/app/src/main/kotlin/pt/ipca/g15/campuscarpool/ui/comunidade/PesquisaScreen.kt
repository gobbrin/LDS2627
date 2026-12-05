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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ViagemEncontrada
import pt.ipca.g15.campuscarpool.domain.DataHoraFormatter
import pt.ipca.g15.campuscarpool.domain.NumerosPt
import pt.ipca.g15.campuscarpool.ui.CINZENTO_TEXTO
import pt.ipca.g15.campuscarpool.ui.EtiquetaCampus
import pt.ipca.g15.campuscarpool.ui.LinhaComDoisNos

/**
 * Pesquisa de viagens ativas por origem, destino, dia e hora mínima (RF-F003-01, RF-F003-02).
 * Os filtros vazios não se enviam; os resultados vêm em páginas de [TAMANHO_PESQUISA].
 */
class PesquisaVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Viagens da página atual. */
    var viagens by mutableStateOf(emptyList<ViagemEncontrada>())
        private set

    /** Página mostrada (a contar de 1) e total de viagens encontradas. */
    var pagina by mutableIntStateOf(1)
        private set
    var total by mutableIntStateOf(0)
        private set

    /** Verdadeiro depois da primeira pesquisa feita: antes disso não se mostra o total (RC23-09). */
    var pesquisou by mutableStateOf(false)
        private set

    /**
     * Filtros da última pesquisa feita, sem a página. «Anterior» e «Seguinte» usam-nos, e não o
     * que estiver escrito nos campos e ainda não foi pesquisado (RC23-08, como o web).
     */
    private var filtroFeito = emptyMap<String, String>()

    /**
     * Pesquisa a página `p`. A data escreve-se em «DD/MM/AAAA» e a hora em «HH:mm», como no
     * formulário da viagem; uma data ou hora inválida mostra o erro sem chamar a API.
     * A API recebe a data em «AAAA-MM-DD» e interpreta-a na hora de Portugal.
     */
    fun procurar(origem: String, destino: String, data: String, hora: String, p: Int = 1) {
        val dia = if (data.isBlank()) null else DataHoraFormatter.lerData(data)
        if (data.isNotBlank() && dia == null) {
            falha(DATA_INVALIDA)
            return
        }
        val horaMinima = if (hora.isBlank()) null else DataHoraFormatter.lerHora(hora)
        if (hora.isNotBlank() && horaMinima == null) {
            falha(HORA_INVALIDA)
            return
        }
        val filtro = mapOf(
            "origem" to origem.trim(),
            "destino" to destino.trim(),
            "data" to dia?.toString().orEmpty(),
            "hora" to horaMinima?.toString().orEmpty()
        ).filterValues { it.isNotBlank() }
        pedirPagina(filtro, p)
    }

    /** Mostra a página `p` da última pesquisa feita, com os mesmos filtros (RC23-08). */
    fun mudarPagina(p: Int) {
        if (!pesquisou) return
        pedirPagina(filtroFeito, p)
    }

    /**
     * Pede a página `p` com `filtro`; se correr bem, guarda os filtros como os da pesquisa feita.
     * Se a API falhar, fica só a mensagem de erro (ver [esquecerResultados]).
     */
    private fun pedirPagina(filtro: Map<String, String>, p: Int) {
        val comPagina =
            filtro + mapOf("pagina" to p.toString(), "tamanho" to TAMANHO_PESQUISA.toString())
        tarefa {
            val resultado = obter { api.pesquisar(comPagina) }
            if (resultado == null) {
                esquecerResultados()
                return@tarefa
            }
            viagens = resultado.viagens.orEmpty()
            pagina = p
            total = resultado.total
            filtroFeito = filtro
            pesquisou = true
        }
    }

    /**
     * Apaga o resultado da pesquisa anterior depois de uma falha da API (TSM-025, RNF-USA-02): a
     * falha tem de se distinguir do estado vazio, por isso não fica por baixo do erro nem a lista
     * antiga nem «0 viagens encontradas» com a sugestão de outros filtros. Volta ao estado de
     * antes da primeira pesquisa; «Anterior» e «Seguinte» ficam inativos até nova pesquisa.
     */
    private fun esquecerResultados() {
        viagens = emptyList()
        pagina = 1
        total = 0
        pesquisou = false
    }

    /** Há página seguinte quando as páginas já vistas não chegam ao total. */
    val haSeguinte get() = pagina * TAMANHO_PESQUISA < total

    companion object {
        const val TAMANHO_PESQUISA = 20
        const val DATA_INVALIDA = "Indica a data no formato DD/MM/AAAA."
        const val HORA_INVALIDA = "Indica a hora no formato HH:mm."
    }
}

/**
 * Ecrã de pesquisa. Desenho A (passo A3): o total com a nota «Hora de Portugal continental» e os
 * resultados agrupados por dia (`viagensPorDia`), cada um com a hora e a origem e o destino em
 * linha (`ViagemDaPesquisa`). Cada resultado mostra a duração e os pontos adicionais
 * (RF-F003-03) e um botão para o perfil do condutor (RF-F003-04).
 *
 * @param abrirViagem recebe o id da viagem escolhida e abre o detalhe noutro destino.
 * @param abrirPerfil recebe o id do condutor e abre o perfil público dele (`utilizador/{id}`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PesquisaScreen(
    abrirViagem: (String) -> Unit,
    abrirPerfil: (String) -> Unit,
    vm: PesquisaVm = obterVm { PesquisaVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    var origem by rememberSaveable { mutableStateOf("") }
    var destino by rememberSaveable { mutableStateOf("") }
    var data by rememberSaveable { mutableStateOf("") }
    var hora by rememberSaveable { mutableStateOf("") }
    Campo("Origem", origem) { origem = it }
    Campo("Destino", destino) { destino = it }
    Campo("Data (DD/MM/AAAA)", data) { data = it }
    Campo("Hora mínima (HH:mm)", hora) { hora = it }
    Botao("Pesquisar", !vm.ocupado) { vm.procurar(origem, destino, data, hora) }
    Estado(vm)
    // Antes de pesquisar não há total; sem resultados, sugere outros filtros (UC-F003-01 E2).
    if (vm.pesquisou) {
        Text(textoDoTotal(vm.total))
        // Decisão c: junto ao total, a nota de que as horas da lista são de Portugal
        // (RNF-FIA-04), seja qual for o fuso do telemóvel; só quando há resultados, como no web.
        if (vm.viagens.isNotEmpty()) {
            Text(
                HORA_DE_PORTUGAL,
                color = CINZENTO_TEXTO,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (vm.total == 0) Text(SEM_RESULTADOS)
    }
    // Desenho A (A3, decisão 8): um cabeçalho por dia e, em cada viagem, só a hora.
    for (dia in viagensPorDia(vm.viagens)) {
        CabecalhoDoDia(dia.titulo)
        dia.viagens.forEachIndexed { i, v ->
            if (i > 0) HorizontalDivider()
            ViagemDaPesquisa(v, !vm.ocupado, abrirViagem, abrirPerfil)
        }
    }
    // FlowRow: com o texto ampliado, «Seguinte» passa para a linha seguinte (RC23-21).
    FlowRow {
        Botao("Anterior", !vm.ocupado && vm.pagina > 1) { vm.mudarPagina(vm.pagina - 1) }
        Botao("Seguinte", !vm.ocupado && vm.haSeguinte) { vm.mudarPagina(vm.pagina + 1) }
    }
}

/**
 * Uma viagem da pesquisa (desenho A, como a linha do web): a hora à esquerda e, à direita, a
 * origem e o destino em linha com dois nós (`LinhaComDoisNos`), o condutor e a classificação, a
 * distância e a duração, os lugares, os pontos adicionais (RF-F003-03), «Consultar detalhe» e o
 * perfil do condutor (RF-F003-04). Recebe a viagem, se os botões estão ativos (não durante um
 * pedido) e o que fazer ao abrir o detalhe (id da viagem) ou o perfil (id do condutor).
 */
@Composable
private fun ViagemDaPesquisa(
    v: ViagemEncontrada,
    ativo: Boolean,
    abrirViagem: (String) -> Unit,
    abrirPerfil: (String) -> Unit
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // A coluna da hora cresce com o texto ampliado, em vez de partir «07:40» (RC23-21).
        Text(
            horaPt(v.partidaEm),
            Modifier.widthIn(min = 56.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinhaComDoisNos(v.origem, v.destino)
            Text(textoDoCondutor(v.condutor?.nome, v.condutor?.classificacaoMedia))
            Text(textoDaDistancia(v.distanciaKm, v.duracaoMinutos))
            EtiquetaCampus(textoDosLugares(v.lugaresDisponiveis))
            Text(textoDosPontos(v.pontosAdicionais))
            BotaoSecundario("Consultar detalhe", ativo) { abrirViagem(v.id) }
            // O perfil é um botão de texto, como «Perfil de <nome>» no detalhe (A1).
            v.condutor?.let { condutor ->
                TextButton(onClick = { abrirPerfil(condutor.id) }, enabled = ativo) {
                    Text("Perfil de ${condutor.nome}")
                }
            }
        }
    }
}

/**
 * Cabeçalho de um dia da pesquisa, por exemplo «Segunda-feira, 30 de novembro», numa faixa de
 * fundo claro como no web (`.resultados .dia`). É um cabeçalho para o TalkBack, para se saltar
 * de dia em dia.
 */
@Composable
private fun CabecalhoDoDia(titulo: String) {
    Text(
        titulo,
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
    )
}

/** Fundo do cabeçalho de cada dia, o mesmo do web (`#e9eddf`). */

/** Viagens de um mesmo dia de partida (hora de Portugal) e o cabeçalho desse dia. */
data class ViagensDoDia(val titulo: String, val viagens: List<ViagemEncontrada>)

/**
 * Agrupa as viagens por dia de partida, em hora de Portugal (desenho A, decisão 8). Recebe as
 * viagens pela ordem da API (por partida) e devolve um grupo por dia, pela mesma ordem, com o
 * cabeçalho por extenso (`DataHoraFormatter.diaPorExtenso`). O `groupBy` mantém a ordem em que
 * cada dia aparece pela primeira vez. Uma data que não se consegue ler fica num grupo próprio.
 */
fun viagensPorDia(viagens: List<ViagemEncontrada>): List<ViagensDoDia> =
    viagens.groupBy { DataHoraFormatter.campos(it.partidaEm)?.data ?: it.partidaEm }
        .values
        .map { doDia ->
            ViagensDoDia(DataHoraFormatter.diaPorExtenso(doDia.first().partidaEm), doDia)
        }

/** Nota junto ao total da pesquisa (decisão c), o mesmo texto do web. */
const val HORA_DE_PORTUGAL = "Hora de Portugal continental"

/** Sugestão quando a pesquisa não encontra nada (UC-F003-01 E2, RC23-09). */
const val SEM_RESULTADOS =
    "Nenhuma viagem corresponde à pesquisa. Experimenta outros filtros ou outra data."

/** «1 viagem encontrada» ou «N viagens encontradas» (singular só para 1). */
fun textoDoTotal(total: Int): String =
    if (total == 1) "1 viagem encontrada" else "$total viagens encontradas"

/** Pontos adicionais da rota (RF-F003-03): «1 ponto adicional» ou «N pontos adicionais». */
fun textoDosPontos(pontos: Int): String =
    if (pontos == 1) "1 ponto adicional" else "$pontos pontos adicionais"

/**
 * «Condutor: nome · Classificação 4,3», como no web (RF-F007-10, RC27-12): a média com vírgula e
 * a mesma função do perfil ([NumerosPt.umaCasa], RC27-C2). Sem nome mostra «—» e sem média
 * «Sem avaliações» (sem «classificação» antes).
 */
fun textoDoCondutor(nome: String?, media: Double?): String {
    val classificacao = media?.let { "Classificação ${NumerosPt.umaCasa(it)}" } ?: "Sem avaliações"
    return "Condutor: ${nome ?: "—"} · $classificacao"
}
