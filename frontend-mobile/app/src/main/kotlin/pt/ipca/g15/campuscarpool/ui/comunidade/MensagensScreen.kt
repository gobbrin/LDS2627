package pt.ipca.g15.campuscarpool.ui.comunidade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pt.ipca.g15.campuscarpool.data.remote.AvisoDaViagem
import pt.ipca.g15.campuscarpool.data.remote.ComunidadeApi
import pt.ipca.g15.campuscarpool.data.remote.ErrosApi
import pt.ipca.g15.campuscarpool.data.remote.MensagemIndividual
import pt.ipca.g15.campuscarpool.data.remote.NovaMensagem
import pt.ipca.g15.campuscarpool.data.remote.NovoAviso
import pt.ipca.g15.campuscarpool.data.remote.ResumoConversa
import pt.ipca.g15.campuscarpool.domain.model.Resultado
import pt.ipca.g15.campuscarpool.ui.AvatarCampus
import pt.ipca.g15.campuscarpool.ui.CartaoCampus
import pt.ipca.g15.campuscarpool.ui.Titulo

/** Lista de conversas 1 para 1 (RF-F005-08), paginada: `{ total, pagina, tamanho, conversas }`. */
class ConversasVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Conversas de todas as páginas já lidas, da mais recente para a mais antiga. */
    var conversas by mutableStateOf(emptyList<ResumoConversa>())
        private set

    /** Última página lida e total de conversas devolvido pela API. */
    var pagina by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set

    private var tamanhoPagina by mutableIntStateOf(TAMANHO_CONVERSAS)

    /** Usa a posição da página na API, mesmo quando se mostram menos conversas por haver repetidas. */
    val haMais get() = pagina.toLong() * tamanhoPagina < total

    /** Volta a ler a primeira página. */
    fun listar() = tarefa { lerPagina(1) }

    /** Acrescenta a página seguinte às conversas já mostradas. */
    fun mais() = tarefa { lerPagina(pagina + 1) }

    /** Verdadeiro depois da primeira leitura bem-sucedida (só então se diz «sem conversas»). */
    val lida get() = pagina > 0

    /**
     * Lê a página `p`: a página 1 substitui a lista, as seguintes acrescentam. Uma mensagem nova
     * entre duas leituras muda a ordem e a página seguinte pode repetir uma conversa já mostrada;
     * a repetida não entra duas vezes (RC25-10).
     */
    private suspend fun lerPagina(p: Int) {
        val resposta = obter { api.conversas(p, TAMANHO_CONVERSAS) } ?: return
        val novas = resposta.conversas.orEmpty()
        conversas = if (p == 1) novas else (conversas + novas).distinctBy { it.outroUtilizadorId }
        tamanhoPagina = resposta.tamanho
        pagina = p
        total = resposta.total
    }
}

/**
 * Uma conversa 1 para 1 com `outroId` (RF-F005-01, RF-F005-09). Mostra as mensagens mais
 * recentes; «Mensagens anteriores» pede as de antes da mais antiga (`antesDe`). Como as
 * mensagens chegam por polling (sem tempo real), o ecrã chama [atualizar] a cada
 * [INTERVALO_POLLING_MS] milissegundos.
 */
class ConversaVm(api: ComunidadeApi, utilizadorId: () -> String?) :
    ComunidadeVm(api, utilizadorId) {
    /** Utilizador com quem se fala. */
    var outroId = ""
        private set

    /** Mensagens por ordem cronológica (a mais antiga primeiro). */
    var mensagens by mutableStateOf(emptyList<MensagemIndividual>())
        private set

    private var cursorAnteriores by mutableStateOf<String?>(null)

    /** Verdadeiro enquanto houver um cursor para pedir mensagens mais antigas. */
    val haAnteriores get() = cursorAnteriores != null

    /** Último id da página mais recente confirmada pela API (RF-F005-09). */
    private var ultimaLida: String? = null
    private var consultaRecentes: Job? = null

    /** Nome do outro utilizador, mostrado no título e nas mensagens dele. */
    var nome by mutableStateOf("")
        private set

    /** Verdadeiro depois de lidas as mensagens recentes (só então se diz «ainda não há»). */
    var lida by mutableStateOf(false)
        private set

    /**
     * Abre a conversa com `id` e lê as mensagens mais recentes. Sem `nomeConhecido` (conversa
     * aberta de uma notificação), lê o nome do perfil público.
     */
    fun abrir(id: String, nomeConhecido: String = "") {
        // Rodar o ecrã volta a chamar `abrir` com o mesmo id: as mensagens já lidas, incluindo as
        // anteriores, ficam como estão (RC25-12).
        if (ocupado || (id == outroId && lida)) return
        consultaRecentes?.cancel()
        cursorAnteriores = null
        ultimaLida = null
        mensagens = emptyList()
        lida = false
        if (eProprio(id)) {
            outroId = ""
            nome = "a tua conta"
            falha("Não podes consultar uma conversa contigo próprio.")
            return
        }
        outroId = id
        nome = nomeConhecido
        tarefa {
            if (nome.isBlank()) lerNome()
            atualizarRecentes(id, emFundo = false)
        }
    }

    /**
     * Lê o nome do perfil público (`GET utilizadores/{id}`). Uma falha não escreve em `erro`: a
     * conversa funciona na mesma e fica «Utilizador».
     */
    private suspend fun lerNome() {
        val resultado = ErrosApi.executar { api.perfilPublico(outroId) }
        nome = if (resultado is Resultado.Sucesso) resultado.valor.nome else NOME_DESCONHECIDO
    }

    /** Lê as anteriores pelo cursor e chama `antesDeJuntar` antes de as inserir (RF-F005-09). */
    fun anteriores(antesDeJuntar: () -> Unit = {}) {
        val cursor = cursorAnteriores ?: return
        tarefa {
            val antigas = obter { api.mensagens(outroId, cursor) } ?: return@tarefa
            val seguinte = cursorDaPagina(antigas)
            if (seguinte == cursor) {
                falha("Cursor de mensagens repetido.")
                return@tarefa
            }
            if (antigas.isNotEmpty()) antesDeJuntar()
            mensagens = juntarMensagens(antigas, mensagens)
            cursorAnteriores = seguinte
        }
    }

    /**
     * Lê as recentes em fundo e recupera eventuais páginas em falta. Enquanto uma consulta ou
     * tarefa estiver a decorrer, espera pelo próximo ciclo de polling (RF-F005-09).
     */
    fun atualizar() {
        val id = outroId
        if (ocupado || consultaRecentes?.isActive == true || id.isBlank() || eProprio(id)) return
        consultaRecentes = viewModelScope.launch {
            atualizarRecentes(id, emFundo = true)
        }
    }

    /**
     * Envia uma mensagem (RF-F005-01; 1 a 1000 caracteres, RF-F005-02; nunca para si próprio,
     * P-15) e volta a ler as recentes, juntando-as às do ecrã: as anteriores já lidas ficam.
     * `limpar` apaga o campo de texto depois de enviada.
     */
    fun enviar(conteudo: String, limpar: () -> Unit) {
        val texto = conteudo.trim()
        val id = outroId
        if (texto.isEmpty() || texto.length > MAXIMO_MENSAGEM || id.isBlank() || eProprio(id)) {
            return
        }
        tarefa {
            consultaRecentes?.cancel()
            if (obter { api.mensagem(NovaMensagem(id, texto)) } != null) {
                limpar()
                atualizarRecentes(id, emFundo = false)
            }
        }
    }

    /**
     * Lê a página mais recente de `id`. Numa conversa já lida, segue o cursor até à última
     * mensagem conhecida ou ao fim do histórico. Só junta as páginas depois de as ler todas,
     * para que uma falha possa ser repetida a partir da mesma mensagem (RF-F005-09).
     */
    private suspend fun atualizarRecentes(id: String, emFundo: Boolean) {
        val recentes = lerPagina(id, null, emFundo) ?: return
        if (!lida) {
            mensagens = juntarMensagens(mensagens, recentes)
            cursorAnteriores = cursorDaPagina(recentes)
            ultimaLida = recentes.lastOrNull()?.id
            lida = true
            return
        }

        val ancora = ultimaLida
        val cursores = mutableSetOf<String>()
        val paginas = ArrayDeque<List<MensagemIndividual>>()
        var pagina = recentes
        paginas.addFirst(pagina)
        while (pagina.none { it.id == ancora }) {
            val cursor = cursorDaPagina(pagina) ?: break
            if (!cursores.add(cursor)) {
                if (!emFundo) falha("Cursor de mensagens repetido.")
                return
            }
            pagina = lerPagina(id, cursor, emFundo) ?: return
            paginas.addFirst(pagina)
        }

        mensagens = juntarMensagens(mensagens, paginas.flatten())
        ultimaLida = recentes.lastOrNull()?.id ?: ancora
    }

    /** Devolve a página de `id` a partir do cursor, ou null em caso de falha. */
    private suspend fun lerPagina(
        id: String,
        cursor: String?,
        emFundo: Boolean
    ): List<MensagemIndividual>? {
        if (!emFundo) return obter { api.mensagens(id, cursor) }
        val resposta = ErrosApi.executar { api.mensagens(id, cursor) }
        return (resposta as? Resultado.Sucesso)?.valor
    }

    /** Devolve o `antesDe` indicado pela API para uma página cheia, ou `null` no fim (RF-F005-09). */
    private fun cursorDaPagina(pagina: List<MensagemIndividual>): String? =
        pagina.takeIf { it.size == ComunidadeApi.TAMANHO_CONVERSA }?.first()?.id

    /** Junta duas listas sem repetir ids e conserva a ordem da API nas mensagens do mesmo instante. */
    private fun juntarMensagens(
        atuais: List<MensagemIndividual>,
        novas: List<MensagemIndividual>
    ): List<MensagemIndividual> {
        val porId = novas.associateBy { it.id }
        return (atuais.distinctBy { it.id }.filterNot { it.id in porId } + porId.values)
            .sortedBy { runCatching { Instant.parse(it.enviadoEm) }.getOrNull() }
    }

    companion object {
        const val MAXIMO_MENSAGEM = 1000

        /** Nome mostrado quando o perfil do outro utilizador não se pode ler. */
        const val NOME_DESCONHECIDO = "Utilizador"

        /** Intervalo do polling das mensagens (10 s: longe do limite de 100 pedidos/min). */
        const val INTERVALO_POLLING_MS = 10_000L
    }
}

/**
 * Lista de conversas (separador «Mensagens»), cada uma com o nome, a data da última mensagem e o
 * início do texto. `abrirConversa` recebe o id e o nome do outro utilizador e abre a conversa.
 */
@Composable
fun MensagensScreen(
    abrirConversa: (String, String) -> Unit,
    vm: ConversasVm = obterVm { ConversasVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    LaunchedEffect(Unit) { vm.listar() }
    Titulo("Mensagens individuais")
    Estado(vm)
    Botao("Atualizar conversas", !vm.ocupado) { vm.listar() }
    // UC-F005-02 A1: diz que não há conversas e como começar uma.
    if (vm.lida && vm.conversas.isEmpty()) Text(SEM_CONVERSAS)
    for (c in vm.conversas) {
        CartaoCampus {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AvatarCampus(c.outroUtilizadorNome)
                Botao(textoDaConversa(c), !vm.ocupado) {
                    abrirConversa(c.outroUtilizadorId, c.outroUtilizadorNome)
                }
            }
        }
    }
    if (vm.haMais) {
        Botao("Mais conversas", !vm.ocupado) { vm.mais() }
    }
}

/**
 * Texto de uma entrada da lista de conversas (UC-F005-02 passo 2): «nome · data da última
 * mensagem» e, na linha seguinte, o início dessa mensagem (ver [resumoDaMensagem]).
 */
fun textoDaConversa(c: ResumoConversa): String {
    val cabecalho = "${c.outroUtilizadorNome} · ${dataPt(c.ultimaMensagemEm)}"
    return "$cabecalho\n${resumoDaMensagem(c.ultimaMensagem)}"
}

/**
 * Corta o texto da última mensagem a [MAX_RESUMO_MENSAGEM] caracteres, com «…» no fim se for
 * maior. A mensagem pode ter até 1000 caracteres; inteira, o botão ocupava o ecrã todo.
 */
fun resumoDaMensagem(texto: String): String {
    if (texto.length <= MAX_RESUMO_MENSAGEM) return texto
    return texto.take(MAX_RESUMO_MENSAGEM).trimEnd() + "…"
}

/**
 * Destino `conversa/{id}`: mensagens com o utilizador `id` (de nome `nome`), campo para escrever
 * e polling enquanto o ecrã estiver aberto. `polling` a false desliga-o (nos testes de ecrã, um
 * ciclo sem fim não deixaria o ecrã ficar parado).
 */
@Composable
fun ConversaScreen(
    id: String,
    nome: String,
    voltar: () -> Unit,
    vm: ConversaVm = obterVm(id) { ConversaVm(it.comunidadeApi, it.utilizadorAtual()) },
    polling: Boolean = true
) {
    var conteudo by rememberSaveable(id) { mutableStateOf("") }
    val deslocamento = rememberScrollState()
    val topoPrimeira = remember(id) { floatArrayOf(0f) }
    var ancora by remember(id) { mutableStateOf<Pair<String, Float>?>(null) }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id) {
        vm.abrir(id, nome)
        // Só consulta com a aplicação visível: em segundo plano o ciclo pára e recomeça ao voltar
        // (RC25-12). Termina sozinho quando o ecrã sai da composição.
        ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (polling) {
                delay(ConversaVm.INTERVALO_POLLING_MS)
                vm.atualizar()
            }
        }
    }
    Pagina("Conversa com ${vm.nome}", voltar, deslocamento) {
        Estado(vm)
        if (vm.eProprio(id)) return@Pagina
        if (vm.haAnteriores) {
            Botao("Mensagens anteriores", !vm.ocupado) {
                vm.anteriores {
                    ancora = vm.mensagens.firstOrNull()?.let { it.id to topoPrimeira[0] }
                }
            }
        }
        // UC-F005-03 A1: conversa vazia, pronta a escrever.
        if (vm.lida && vm.mensagens.isEmpty()) Text("Ainda não há mensagens. Escreve a primeira.")
        for (m in vm.mensagens) {
            key(m.id) {
                val propria = vm.eProprio(m.remetenteId)
                Row(
                    Modifier.fillMaxWidth().onGloballyPositioned { posicao ->
                        // Mede na coluna para compensar a altura das mensagens inseridas.
                        val topo = posicao.positionInRoot().y + deslocamento.value
                        val primeira = vm.mensagens.firstOrNull()?.id
                        if (m.id == primeira) topoPrimeira[0] = topo
                        val anterior = ancora
                        if (anterior != null && m.id == anterior.first) {
                            ancora = null
                            if (m.id != primeira) {
                                deslocamento.dispatchRawDelta(topo - anterior.second)
                            }
                        }
                    },
                    horizontalArrangement = if (propria) Arrangement.End else Arrangement.Start
                ) {
                    BalaoDaMensagem(m, propria, vm.nome)
                }
            }
        }
        CampoComLimite("Mensagem", conteudo, ConversaVm.MAXIMO_MENSAGEM) { conteudo = it }
        Botao("Enviar", !vm.ocupado && conteudo.isNotBlank()) {
            val rascunho = conteudo
            vm.enviar(rascunho) { if (conteudo == rascunho) conteudo = "" }
        }
    }
}

/**
 * Balão de uma mensagem da conversa: quem a enviou («Tu» ou o nome do outro), o texto e a data
 * em hora de Portugal. As próprias têm a cor principal; as do outro utilizador, a cor neutra.
 */
@Composable
private fun BalaoDaMensagem(m: MensagemIndividual, propria: Boolean, nomeDoOutro: String) {
    Surface(
        modifier = Modifier.widthIn(max = 300.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (propria) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                if (propria) "Tu" else nomeDoOutro,
                style = MaterialTheme.typography.labelLarge
            )
            Text(m.conteudo)
            Text(dataPt(m.enviadoEm), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Avisos do condutor aos passageiros aceites de uma viagem (RF-F005-05, RF-F005-06), com 1 a 100
 * caracteres (RF-F005-10).
 */
class AvisosVm(api: ComunidadeApi, utilizadorId: () -> String?) : ComunidadeVm(api, utilizadorId) {
    var avisos by mutableStateOf(emptyList<AvisoDaViagem>())
        private set

    /** Verdadeiro depois da primeira leitura bem-sucedida (só então se diz «sem avisos»). */
    var lidos by mutableStateOf(false)
        private set

    /** Lê os avisos da viagem `id`. */
    fun carregar(id: String) = tarefa { lerAvisos(id) }

    /**
     * Publica um aviso (só o condutor), volta a ler a lista e confirma o envio (UC-F005-04
     * passo 7, RC25-08); `limpar` apaga o campo.
     */
    fun enviar(id: String, conteudo: String, limpar: () -> Unit) {
        val texto = conteudo.trim()
        if (texto.isEmpty() || texto.length > MAXIMO_AVISO) return
        tarefa {
            if (obter { api.aviso(id, NovoAviso(texto)) } != null) {
                limpar()
                lerAvisos(id)
                aviso = AVISO_ENVIADO
            }
        }
    }

    // Carrega os avisos da viagem indicada e assinala a consulta
    // como concluída após uma resposta válida (RF-F005-06).
    private suspend fun lerAvisos(id: String) {
        avisos = obter { api.avisos(id) } ?: return
        lidos = true
    }

    companion object {
        const val MAXIMO_AVISO = 100
        const val AVISO_ENVIADO = "Aviso enviado aos passageiros aceites."
    }
}

/**
 * Avisos da viagem `id`. Só o condutor (`condutor`) vê o campo para publicar, e só com a viagem
 * Ativa (`viagemAtiva`, UC-F005-04 E3); numa viagem que já não está ativa, o condutor vê porquê
 * em vez do campo (a API recusaria com 409).
 */
@Composable
fun AvisosScreen(
    id: String,
    condutor: Boolean,
    viagemAtiva: Boolean,
    vm: AvisosVm = obterVm(id) { AvisosVm(it.comunidadeApi, it.utilizadorAtual()) }
) {
    var conteudo by rememberSaveable(id) { mutableStateOf("") }
    LaunchedEffect(id) { vm.carregar(id) }
    Titulo("Avisos da viagem")
    Estado(vm)
    Botao("Atualizar avisos", !vm.ocupado) { vm.carregar(id) }
    if (condutor && !viagemAtiva) {
        Text("Só se publicam avisos em viagens ativas.")
    }
    if (condutor && viagemAtiva) {
        CampoComLimite("Aviso aos passageiros aceites", conteudo, AvisosVm.MAXIMO_AVISO) {
            conteudo = it
        }
        Botao("Publicar", !vm.ocupado && conteudo.isNotBlank()) {
            vm.enviar(id, conteudo) { conteudo = "" }
        }
    }
    // UC-F005-05 A1: diz que não há avisos.
    if (vm.lidos && vm.avisos.isEmpty()) Text("Ainda não há avisos nesta viagem.")
    for (a in vm.avisos) {
        Bloco {
            Text(a.conteudo)
            Text(dataPt(a.criadoEm))
        }
    }
}

/** Conversas pedidas por página (a API aceita de 1 a 100; omissão 20). */
const val TAMANHO_CONVERSAS = 20

/** Caracteres da última mensagem mostrados na lista de conversas (como no web). */
const val MAX_RESUMO_MENSAGEM = 80

/** Lista de conversas vazia (UC-F005-02 A1): diz como começar uma. */
const val SEM_CONVERSAS =
    "Ainda não tens conversas. Para começar, abre o perfil de alguém (toca no nome numa " +
        "viagem) e escolhe «Enviar mensagem»."

/**
 * Campo de texto com um limite de caracteres que se vê (UC-F005-01 E1, UC-F005-04 E1; RC25-07):
 * por baixo mostra «n/limite». Um texto colado maior fica cortado no limite, em vez de ser
 * ignorado por inteiro. Recebe o rótulo, o valor, o limite e a função que guarda o valor novo.
 */
@Composable
fun CampoComLimite(rotulo: String, valor: String, limite: Int, mudar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { mudar(it.take(limite)) },
        label = { Text(rotulo) },
        supportingText = { Text("${valor.length}/$limite") },
        modifier = Modifier.fillMaxWidth()
    )
}
